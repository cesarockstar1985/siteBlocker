package com.example.siteblocker

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class MainActivity : AppCompatActivity() {

    private lateinit var toggle: SwitchCompat
    private lateinit var status: TextView
    private lateinit var protectBtn: Button
    private var suppress = false

    private val dpm by lazy { getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager }
    private val adminComponent by lazy { BlockerDeviceAdminReceiver.componentName(this) }

    private val deviceAdminLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshProtectButton() }

    private val createPinLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (!PinManager.hasPin(this)) finish()
    }

    private val verifyPinLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == PinActivity.RESULT_PIN_OK) {
            stopVpn()
        } else {
            setToggle(true)
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            startVpn()
        } else {
            setToggle(false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        toggle = findViewById(R.id.vpn_toggle)
        status = findViewById(R.id.status_text)
        protectBtn = findViewById(R.id.protect_btn)

        protectBtn.setOnClickListener {
            if (dpm.isAdminActive(adminComponent)) return@setOnClickListener
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
                .putExtra(
                    DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    getString(R.string.device_admin_explanation)
                )
            deviceAdminLauncher.launch(intent)
        }

        if (!PinManager.hasPin(this)) {
            val i = Intent(this, PinActivity::class.java)
                .putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_CREATE)
            createPinLauncher.launch(i)
        }

        refreshUi()

        toggle.setOnCheckedChangeListener { _, checked ->
            if (suppress) return@setOnCheckedChangeListener
            if (checked) {
                val prepare = VpnService.prepare(this)
                if (prepare != null) {
                    vpnPermissionLauncher.launch(prepare)
                } else {
                    startVpn()
                }
            } else {
                setToggle(true)
                val i = Intent(this, PinActivity::class.java)
                    .putExtra(PinActivity.EXTRA_MODE, PinActivity.MODE_VERIFY)
                verifyPinLauncher.launch(i)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
        refreshProtectButton()
    }

    private fun refreshProtectButton() {
        val active = dpm.isAdminActive(adminComponent)
        protectBtn.text = getString(
            if (active) R.string.protect_uninstall_active else R.string.protect_uninstall
        )
        protectBtn.isEnabled = !active
        protectBtn.alpha = if (active) 0.5f else 1.0f
    }

    private fun refreshUi() {
        val running = BlockerVpnService.isRunning
        setToggle(running)
        status.text = getString(if (running) R.string.status_on else R.string.status_off)
    }

    private fun setToggle(checked: Boolean) {
        suppress = true
        toggle.isChecked = checked
        suppress = false
        status.text = getString(if (checked) R.string.status_on else R.string.status_off)
    }

    private fun startVpn() {
        BlockerVpnService.isRunning = true
        startService(Intent(this, BlockerVpnService::class.java)
            .setAction(BlockerVpnService.ACTION_START))
        setToggle(true)
    }

    private fun stopVpn() {
        BlockerVpnService.isRunning = false
        startService(Intent(this, BlockerVpnService::class.java)
            .setAction(BlockerVpnService.ACTION_STOP))
        setToggle(false)
    }
}