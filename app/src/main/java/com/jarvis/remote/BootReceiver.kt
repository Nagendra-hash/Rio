package com.jarvis.remote

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** Restores the optional JARVIS PC background link after reboot when enabled by the user. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val prefs = context.getSharedPreferences(RemotePrefs.PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(RemotePrefs.KEY_AUTOLINK, false)) return

        val svc = Intent(context, BackgroundLinkService::class.java)
            .setAction(BackgroundLinkService.ACTION_START)
        if (Build.VERSION.SDK_INT >= 26) {
            context.startForegroundService(svc)
        } else {
            context.startService(svc)
        }
    }
}
