package com.example.siteblocker

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

class

BlockerVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.example.siteblocker.START"
        const val ACTION_STOP = "com.example.siteblocker.STOP"
        private const val TAG = "BlockerVpn"

        @Volatile var isRunning = false

        // Lista mínima de dominios bloqueados. Se hace match por sufijo.
        val BLOCKED = listOf(
            "pornhub.com",
            "xvideos.com",
            "xnxx.com",
            "redtube.com",
            "youporn.com",
            "xhamster.com"
        )
    }

    private var tun: ParcelFileDescriptor? = null
    private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopVpn(); return START_NOT_STICKY }
            else -> startVpn()
        }
        return START_STICKY
    }

    private fun startVpn() {
        if (isRunning) return
        val builder = Builder()
            .setSession("siteBlocker")
            .addAddress("10.0.0.2", 24)
            .addDnsServer("10.0.0.1")     // DNS virtual dentro del TUN → nosotros lo respondemos
            .addRoute("10.0.0.1", 32)     // solo enrutamos hacia ese DNS, el resto va por la red real
        try {
            tun = builder.establish() ?: return
            isRunning = true
            worker = thread(name = "vpn-loop") { loop() }
        } catch (e: Exception) {
            Log.e(TAG, "establish failed", e)
            stopVpn()
        }
    }

    private fun stopVpn() {
        isRunning = false
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        worker = null
        stopSelf()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    private fun loop() {
        val fd = tun ?: return
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)

        val upstream = DatagramSocket().also { protect(it) }

        while (isRunning) {
            val n = try { input.read(buf) } catch (_: Exception) { break }
            if (n <= 0) continue

            // Parse IPv4 header
            val ipHeaderLen = (buf[0].toInt() and 0x0F) * 4
            val protocol = buf[9].toInt() and 0xFF
            if (protocol != 17) continue // solo UDP

            val srcIp = buf.copyOfRange(12, 16)
            val dstIp = buf.copyOfRange(16, 20)
            val srcPort = ((buf[ipHeaderLen].toInt() and 0xFF) shl 8) or (buf[ipHeaderLen + 1].toInt() and 0xFF)
            val dstPort = ((buf[ipHeaderLen + 2].toInt() and 0xFF) shl 8) or (buf[ipHeaderLen + 3].toInt() and 0xFF)
            if (dstPort != 53) continue

            val udpPayloadOffset = ipHeaderLen + 8
            val udpPayloadLen = n - udpPayloadOffset
            if (udpPayloadLen <= 12) continue

            val dns = buf.copyOfRange(udpPayloadOffset, n)
            val qname = parseQName(dns) ?: continue
            val blocked = BLOCKED.any { qname == it || qname.endsWith(".$it") }
            Log.d(TAG, "DNS query: $qname blocked=$blocked")

            val response: ByteArray = if (blocked) {
                buildNxDomain(dns)
            } else {
                forward(upstream, dns) ?: continue
            }

            val packet = buildUdpIpPacket(
                srcIp = dstIp, dstIp = srcIp,
                srcPort = dstPort, dstPort = srcPort,
                payload = response
            )
            try { output.write(packet) } catch (_: Exception) { break }
        }
        try { upstream.close() } catch (_: Exception) {}
    }

    private fun parseQName(dns: ByteArray): String? {
        if (dns.size < 13) return null
        var pos = 12
        val sb = StringBuilder()
        while (pos < dns.size) {
            val len = dns[pos].toInt() and 0xFF
            if (len == 0) break
            if (len and 0xC0 != 0) return null // sin compresión en preguntas
            pos++
            if (pos + len > dns.size) return null
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(String(dns, pos, len, Charsets.US_ASCII))
            pos += len
        }
        return sb.toString().lowercase()
    }

    private fun buildNxDomain(query: ByteArray): ByteArray {
        val out = query.copyOf()
        // flags: QR=1, Opcode=0, AA=0, TC=0, RD=copy, RA=1, RCODE=3 (NXDOMAIN)
        out[2] = (0x81.toByte())
        out[3] = (0x83.toByte())
        // ANCOUNT, NSCOUNT, ARCOUNT = 0
        out[6] = 0; out[7] = 0
        out[8] = 0; out[9] = 0
        out[10] = 0; out[11] = 0
        return out
    }

    private fun forward(socket: DatagramSocket, query: ByteArray): ByteArray? {
        return try {
            val dns = InetAddress.getByName("1.1.1.1")
            socket.send(DatagramPacket(query, query.size, dns, 53))
            val resp = ByteArray(2048)
            val pkt = DatagramPacket(resp, resp.size)
            socket.soTimeout = 3000
            socket.receive(pkt)
            resp.copyOfRange(0, pkt.length)
        } catch (e: Exception) {
            Log.w(TAG, "forward failed: ${e.message}")
            null
        }
    }

    private fun buildUdpIpPacket(
        srcIp: ByteArray, dstIp: ByteArray,
        srcPort: Int, dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val totalLen = 20 + 8 + payload.size
        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)
        // IPv4 header
        buf.put(0x45.toByte())              // version 4 + IHL 5
        buf.put(0)                          // DSCP
        buf.putShort(totalLen.toShort())
        buf.putShort(0)                     // id
        buf.putShort(0)                     // flags + offset
        buf.put(64)                         // TTL
        buf.put(17)                         // UDP
        buf.putShort(0)                     // checksum (lo calculamos después)
        buf.put(srcIp); buf.put(dstIp)
        // UDP header
        buf.putShort(srcPort.toShort())
        buf.putShort(dstPort.toShort())
        buf.putShort((8 + payload.size).toShort())
        buf.putShort(0)                     // UDP checksum 0 = sin verificar
        buf.put(payload)

        val arr = buf.array()
        // IPv4 checksum
        val sum = ipChecksum(arr, 0, 20)
        arr[10] = (sum shr 8).toByte()
        arr[11] = sum.toByte()
        return arr
    }

    private fun ipChecksum(data: ByteArray, off: Int, len: Int): Int {
        var sum = 0
        var i = off
        val end = off + len
        while (i < end - 1) {
            sum += ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
        while (sum shr 16 != 0) sum = (sum and 0xFFFF) + (sum shr 16)
        return sum.inv() and 0xFFFF
    }
}