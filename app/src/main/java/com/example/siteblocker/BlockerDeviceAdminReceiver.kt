package com.example.siteblocker

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent

class BlockerDeviceAdminReceiver : DeviceAdminReceiver() {

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context, BlockerDeviceAdminReceiver::class.java)
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Si desactivás la administración, vas a poder desinstalar siteBlocker y se va a perder el bloqueo."
    }
}