package com.jarvis.remote.ui.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.jarvis.remote.BackgroundLinkService
import com.jarvis.remote.R
import com.jarvis.remote.RemotePrefs
import com.jarvis.remote.ui.components.RioGlassCard
import com.jarvis.remote.ui.components.RioStatusDot
import com.jarvis.remote.ui.theme.RioCyan
import com.jarvis.remote.ui.theme.RioEmerald
import com.jarvis.remote.ui.theme.RioPanel
import com.jarvis.remote.ui.theme.RioTextMuted
import com.jarvis.remote.ui.theme.RioViolet
import com.jarvis.remote.ui.theme.RioVioletContainer
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

private data class PendingSslPrompt(
    val host: String,
    val fingerprint: String,
    val previousFingerprint: String,
    val handler: SslErrorHandler
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun RemoteScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(RemotePrefs.PREFS, Context.MODE_PRIVATE) }
    val defaultUrl = remember { context.getString(R.string.dashboard_url) }

    var currentUrl by remember {
        mutableStateOf(
            prefs.getString(RemotePrefs.KEY_URL, "").takeUnless { it.isNullOrBlank() } ?: defaultUrl
        )
    }
    var linkActive by remember { mutableStateOf(BackgroundLinkService.isRunning()) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var urlDraft by remember { mutableStateOf(currentUrl) }
    var pendingSsl by remember { mutableStateOf<PendingSslPrompt?>(null) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingMicRequest by remember { mutableStateOf<PermissionRequest?>(null) }
    var pendingFileChooser by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val req = pendingMicRequest
        pendingMicRequest = null
        if (req != null) {
            if (granted) req.grant(req.resources) else req.deny()
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        startBackgroundLink(context, prefs)
        linkActive = true
    }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val cb = pendingFileChooser
        pendingFileChooser = null
        cb?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
    }

    val optionalCa = remember { loadOptionalJarvisCa(context) }

    DisposableEffect(Unit) {
        onDispose {
            pendingSsl?.handler?.cancel()
            pendingFileChooser?.onReceiveValue(null)
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RioGlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RioStatusDot(color = if (linkActive) RioEmerald else RioTextMuted)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "JARVIS PC Dashboard",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = currentUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = RioCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        urlDraft = currentUrl
                        showUrlDialog = true
                    },
                    modifier = Modifier.testTag("remote_url_button")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Configure PC URL", tint = RioViolet)
                }

                IconButton(
                    onClick = { webViewRef?.reload() },
                    modifier = Modifier.testTag("remote_reload_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Reload dashboard", tint = RioCyan)
                }

                FilterChip(
                    selected = linkActive,
                    onClick = {
                        if (linkActive) {
                            prefs.edit().putBoolean(RemotePrefs.KEY_AUTOLINK, false).apply()
                            context.startService(
                                Intent(context, BackgroundLinkService::class.java)
                                    .setAction(BackgroundLinkService.ACTION_STOP)
                            )
                            linkActive = false
                        } else {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                startBackgroundLink(context, prefs)
                                linkActive = true
                            }
                        }
                    },
                    label = { Text(if (linkActive) "Linked" else "Link") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (linkActive) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                            contentDescription = "Toggle background PC link",
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = RioVioletContainer,
                        selectedLabelColor = RioViolet,
                        selectedLeadingIconColor = RioEmerald
                    ),
                    modifier = Modifier.testTag("remote_link_toggle")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewRef = this
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.allowFileAccess = false
                        settings.allowContentAccess = true

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean = false

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                view?.evaluateJavascript(
                                    "(function(){try{return localStorage.getItem('jarvis_device_token')||'';}catch(e){return '';}})()"
                                ) { raw ->
                                    val clean = raw?.trim()?.trim('"') ?: ""
                                    if (clean.length >= 16) {
                                        prefs.edit().putString(RemotePrefs.KEY_TOKEN, clean).apply()
                                    }
                                }
                            }

                            @SuppressLint("WebViewClientOnReceivedSslError")
                            override fun onReceivedSslError(
                                view: WebView?,
                                handler: SslErrorHandler,
                                error: SslError
                            ) {
                                val cert = extractX509(error.certificate)
                                if (cert != null && optionalCa != null) {
                                    val verified = runCatching {
                                        cert.verify(optionalCa.publicKey)
                                        true
                                    }.getOrDefault(false)
                                    if (verified) {
                                        handler.proceed()
                                        return
                                    }
                                }

                                val fp = cert?.let { sha256Fingerprint(it) }.orEmpty()
                                val saved = prefs.getString(RemotePrefs.KEY_TOFU, "").orEmpty()
                                if (fp.isNotEmpty() && fp == saved) {
                                    handler.proceed()
                                    return
                                }

                                val host = runCatching { Uri.parse(error.url).host }.getOrNull() ?: "LAN Host"
                                pendingSsl = PendingSslPrompt(
                                    host = host,
                                    fingerprint = fp.ifBlank { "Unavailable" },
                                    previousFingerprint = saved,
                                    handler = handler
                                )
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onPermissionRequest(request: PermissionRequest) {
                                val wantsAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                if (!wantsAudio) {
                                    request.deny()
                                    return
                                }
                                val granted = ContextCompat.checkSelfPermission(
                                    ctx,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    request.grant(request.resources)
                                } else {
                                    pendingMicRequest = request
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?
                            ): Boolean {
                                pendingFileChooser?.onReceiveValue(null)
                                pendingFileChooser = filePathCallback
                                fileChooserLauncher.launch(arrayOf("*/*"))
                                return true
                            }
                        }

                        loadUrl(currentUrl)
                    }
                }
            )
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            containerColor = RioPanel,
            title = { Text("JARVIS PC Dashboard URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Point to your LAN or Tailscale JARVIS server (HTTPS recommended).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("remote_url_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = urlDraft.trim()
                        if (cleaned.startsWith("http://") || cleaned.startsWith("https://")) {
                            currentUrl = cleaned
                            prefs.edit()
                                .putString(RemotePrefs.KEY_URL, cleaned)
                                .remove(RemotePrefs.KEY_TOFU)
                                .apply()
                            webViewRef?.loadUrl(cleaned)
                        }
                        showUrlDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RioViolet)
                ) {
                    Text("Connect")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingSsl?.let { prompt ->
        AlertDialog(
            onDismissRequest = {
                prompt.handler.cancel()
                pendingSsl = null
            },
            containerColor = RioPanel,
            title = {
                Text(
                    if (prompt.previousFingerprint.isBlank()) "Trust LAN Certificate?"
                    else "Certificate Fingerprint Changed"
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Host: ${prompt.host}",
                        style = MaterialTheme.typography.bodySmall,
                        color = RioCyan
                    )
                    Text(
                        text = "SHA-256: ${prompt.fingerprint}",
                        style = MaterialTheme.typography.labelSmall
                    )
                    if (prompt.previousFingerprint.isNotBlank()) {
                        Text(
                            text = "Previously trusted: ${prompt.previousFingerprint}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (prompt.fingerprint != "Unavailable") {
                            prefs.edit().putString(RemotePrefs.KEY_TOFU, prompt.fingerprint).apply()
                        }
                        prompt.handler.proceed()
                        pendingSsl = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RioViolet)
                ) {
                    Text("Trust & Pin")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        prompt.handler.cancel()
                        pendingSsl = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun startBackgroundLink(context: Context, prefs: android.content.SharedPreferences) {
    prefs.edit().putBoolean(RemotePrefs.KEY_AUTOLINK, true).apply()
    val intent = Intent(context, BackgroundLinkService::class.java)
        .setAction(BackgroundLinkService.ACTION_START)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

private fun loadOptionalJarvisCa(context: Context): X509Certificate? = runCatching {
    val resId = context.resources.getIdentifier("jarvis_ca", "raw", context.packageName)
    if (resId == 0) return null
    val cf = CertificateFactory.getInstance("X.509")
    context.resources.openRawResource(resId).use { cf.generateCertificate(it) as? X509Certificate }
}.getOrNull()

@Suppress("DEPRECATION")
private fun extractX509(sslCert: SslCertificate?): X509Certificate? {
    if (sslCert == null) return null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        return sslCert.x509Certificate
    }
    val bundle = SslCertificate.saveState(sslCert)
    val bytes = bundle.getByteArray("x509-certificate") ?: return null
    return runCatching {
        CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(bytes)) as? X509Certificate
    }.getOrNull()
}

private fun sha256Fingerprint(cert: X509Certificate): String = runCatching {
    val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
    digest.joinToString(":") { "%02X".format(it) }
}.getOrDefault("")
