package org.schabi.newpipe

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.ui.data.AppPreferences
import org.schabi.newpipe.ui.data.MediaCacheManager
import org.schabi.newpipe.ui.screens.NewPipeApp
import org.schabi.newpipe.util.NavigationHelper

class NewMainActivity : AppCompatActivity() {

    private var isFullscreen by mutableStateOf(false)
    private var incomingVideoUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Sincronizar idioma/región del extractor y caché antes de cargar la UI
        AppPreferences.syncExtractorLocalization(this)
        MediaCacheManager.applyImageCacheConfig(this)
        MediaCacheManager.warmUpVideoCacheAsync(this)

        requestNotificationPermissionIfNeeded()
        incomingVideoUrl = extractIncomingUrl(intent)

        setContent {
            NewPipeApp(
                initialVideoUrl = incomingVideoUrl,
                isFullscreen = isFullscreen,
                onSetFullscreen = { enable -> setFullscreenMode(enable) },
                onPlayBackground = { streamInfo ->
                    Toast.makeText(this, "Iniciando en segundo plano...", Toast.LENGTH_SHORT).show()
                    NavigationHelper.playOnBackgroundPlayer(
                        this,
                        SinglePlayQueue(streamInfo),
                        true
                    )
                },
                onPlayPopup = { streamInfo ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                        Toast.makeText(
                            this,
                            "Activa el permiso 'Mostrar sobre otras apps' para usar la ventana flotante",
                            Toast.LENGTH_LONG
                        ).show()
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                    } else {
                        NavigationHelper.playOnPopupPlayer(
                            this,
                            SinglePlayQueue(streamInfo),
                            true
                        )
                    }
                },
                onShare = { title, url ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, title)
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Compartir video"))
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUrl(intent)?.let { url ->
            incomingVideoUrl = url
        }
    }

    private fun extractIncomingUrl(intent: Intent?): String? {
        val raw = intent?.dataString ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
        return raw?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }
    }

    private fun setFullscreenMode(enable: Boolean) {
        isFullscreen = enable
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enable) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
