package com.tvkontrol.tv

import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Lets the app put the TV to sleep with DevicePolicyManager.lockNow(). */
class AdminReceiver : DeviceAdminReceiver()

/** Starts the control service after the TV boots or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ControlService.start(context)
    }
}
