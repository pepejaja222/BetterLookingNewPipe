package org.schabi.newpipe.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONObject
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.YouTubeAccountProfile
import java.net.URLEncoder

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeLoginDialog(
    onDismiss: () -> Unit,
    onAccountConnected: (YouTubeAccountProfile) -> Unit
) {
    val context = LocalContext.current
    val loginUrl = remember {
        val lang = AppPreferences.getContentLanguage(context).ifBlank { "es" }
        val encodedLang = URLEncoder.encode(lang, "UTF-8")
        "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fm.youtube.com%2F&hl=$encodedLang"
    }

    var isLoading by remember { mutableStateOf(true) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var alreadyCaptured by remember { mutableStateOf(false) }

    fun collectMergedYouTubeCookies(): String {
        val cookieMgr = CookieManager.getInstance()
        cookieMgr.flush()
        val domains = listOf(
            "https://www.youtube.com",
            "https://m.youtube.com",
            "https://youtube.com"
        )
        val cookieMap = linkedMapOf<String, String>()
        for (domain in domains) {
            val raw = cookieMgr.getCookie(domain).orEmpty()
            raw.split(";").forEach { part ->
                val trimmed = part.trim()
                val eqIdx = trimmed.indexOf('=')
                if (eqIdx > 0) {
                    val key = trimmed.substring(0, eqIdx).trim()
                    val value = trimmed.substring(eqIdx + 1).trim()
                    if (key.isNotEmpty() && value.isNotEmpty()) {
                        cookieMap[key] = value
                    }
                }
            }
        }
        return cookieMap.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun captureProfileFromWebView(view: WebView?) {
        if (alreadyCaptured) return
        val freshCookies = collectMergedYouTubeCookies()
        if (view == null) {
            alreadyCaptured = true
            onAccountConnected(
                YouTubeAccountProfile(
                    name = "Cuenta de Google",
                    email = "",
                    avatarUrl = "",
                    cookies = freshCookies
                )
            )
            return
        }

        val jsExtract = """
            (function() {
                try {
                    var img = document.querySelector('img[alt*="Avatar"], img[alt*="perfil"], button[aria-label*="Cuenta"] img, ytm-topbar-menu-button-renderer img');
                    var avatar = img ? (img.src || '') : '';
                    var labelBtn = document.querySelector('button[aria-label*="Cuenta"], button[aria-label*="Account"]');
                    var rawLabel = labelBtn ? (labelBtn.getAttribute('aria-label') || '') : '';
                    var emailMatch = (document.body && document.body.innerText) ? document.body.innerText.match(/[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}/) : null;
                    var email = emailMatch ? emailMatch[0] : '';
                    return JSON.stringify({ avatar: avatar, label: rawLabel, email: email });
                } catch (e) {
                    return JSON.stringify({ avatar: '', label: '', email: '' });
                }
            })();
        """.trimIndent()

        view.evaluateJavascript(jsExtract) { rawResult ->
            if (alreadyCaptured) return@evaluateJavascript
            alreadyCaptured = true
            val finalCookies = collectMergedYouTubeCookies().ifBlank { freshCookies }
            var avatarUrl = ""
            var parsedName = "Cuenta de Google"
            var parsedEmail = ""
            runCatching {
                val cleaned = rawResult
                    ?.trim()
                    ?.removeSurrounding("\"")
                    ?.replace("\\\"", "\"")
                    ?.replace("\\\\", "\\")
                if (!cleaned.isNullOrBlank()) {
                    val obj = JSONObject(cleaned)
                    avatarUrl = obj.optString("avatar", "")
                    parsedEmail = obj.optString("email", "")
                    val lbl = obj.optString("label", "")
                    if (lbl.contains(":")) {
                        val candidate = lbl.substringAfter(":").trim()
                        if (candidate.isNotBlank()) parsedName = candidate
                    } else if (parsedEmail.isNotBlank()) {
                        parsedName = parsedEmail.substringBefore("@")
                    }
                }
            }
            onAccountConnected(
                YouTubeAccountProfile(
                    name = parsedName,
                    email = parsedEmail,
                    avatarUrl = avatarUrl,
                    cookies = finalCookies
                )
            )
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text("Iniciar sesión con Google") },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar")
                        }
                    },
                    actions = {
                        TextButton(onClick = { captureProfileFromWebView(webViewRef) }) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Text("Listo")
                        }
                    }
                )

                if (isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                val cookieManager = CookieManager.getInstance()
                                cookieManager.setAcceptCookie(true)
                                cookieManager.setAcceptThirdPartyCookies(this, true)

                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.userAgentString = settings.userAgentString
                                    .replace("; wv", "")
                                    .replace("Version/4.0 ", "")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        isLoading = newProgress < 100
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean = false

                                    override fun onPageStarted(
                                        view: WebView?,
                                        url: String?,
                                        favicon: Bitmap?
                                    ) {
                                        isLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        val currentUrl = url.orEmpty()
                                        if (!alreadyCaptured && currentUrl.contains("youtube.com")) {
                                            val previewCookies = collectMergedYouTubeCookies()
                                            if (previewCookies.contains("SAPISID=") ||
                                                previewCookies.contains("__Secure-3PSID=") ||
                                                previewCookies.contains("__Secure-3PAPISID=")
                                            ) {
                                                view?.postDelayed({
                                                    captureProfileFromWebView(view)
                                                }, 1500L)
                                            }
                                        }
                                    }
                                }

                                webViewRef = this
                                loadUrl(loginUrl)
                            }
                        }
                    )
                }
            }
        }
    }
}
