package com.jarvis.remote

import android.content.Context
import android.widget.Toast

/** SharedPreferences constants shared by the Remote PC tab, BackgroundLinkService, and BootReceiver. */
object RemotePrefs {
    const val PREFS = "jarvis_remote"
    const val KEY_URL = "dashboard_url"
    const val KEY_TOFU = "tofu_fp"
    const val KEY_TOKEN = "device_token"
    const val KEY_AUTOLINK = "autolink"

    @JvmStatic
    fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
