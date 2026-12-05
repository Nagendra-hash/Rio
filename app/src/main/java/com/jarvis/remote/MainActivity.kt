package com.jarvis.remote

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.jarvis.remote.ai.GeminiAiService
import com.jarvis.remote.ai.configureAppCheck
import com.jarvis.remote.data.JarvisRepository
import com.jarvis.remote.data.cloud.FirestoreJarvisRepository
import com.jarvis.remote.data.local.JarvisDatabase
import com.jarvis.remote.data.local.JarvisPreferences
import com.jarvis.remote.data.local.LocalImageStore
import com.jarvis.remote.ui.JarvisApp
import com.jarvis.remote.ui.theme.JarvisRioTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must execute first before any Firebase.ai / App Check usage.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        ingestRemoteExtras(intent)

        val dao = JarvisDatabase.getInstance(applicationContext).jarvisDao()
        val cloudRepo = FirestoreJarvisRepository(applicationContext)
        val repository = JarvisRepository(dao, cloudRepo)
        val aiService = GeminiAiService()
        val preferences = JarvisPreferences(applicationContext)
        val imageStore = LocalImageStore(applicationContext)

        setContent {
            JarvisRioTheme {
                JarvisApp(
                    repository = repository,
                    aiService = aiService,
                    preferences = preferences,
                    imageStore = imageStore
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ingestRemoteExtras(intent)
    }

    private fun ingestRemoteExtras(intent: Intent?) {
        if (intent == null) return
        val prefs = getSharedPreferences(RemotePrefs.PREFS, MODE_PRIVATE)
        val token = intent.getStringExtra("device_token")
        if (!token.isNullOrBlank()) {
            prefs.edit().putString(RemotePrefs.KEY_TOKEN, token).apply()
        }
        val url = intent.getStringExtra("dashboard_url")
        if (!url.isNullOrBlank()) {
            prefs.edit().putString(RemotePrefs.KEY_URL, url).apply()
        }
    }
}
