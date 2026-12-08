package org.schabi.newpipe

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.schabi.newpipe.download.DownloadActivity
import org.schabi.newpipe.download.DownloadDialog
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.ui.screens.NewPipeApp
import org.schabi.newpipe.util.NavigationHelper

class NewMainActivity : AppCompatActivity() {

    private var isFullscreen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val incomingUrl = intent?.dataString

        setContent {
            NewPipeApp(
                initialVideoUrl = incomingUrl,
                isFullscreen = isFullscreen,
                onSetFullscreen = { enable -> setFullscreenMode(enable) },
                onPlayBackground = { streamInfo ->
                    NavigationHelper.playOnBackgroundPlayer(
                        this,
                        SinglePlayQueue(streamInfo),
                        false
                    )
                },
                onPlayPopup = { streamInfo ->
                    NavigationHelper.playOnPopupPlayer(
                        this,
                        SinglePlayQueue(streamInfo),
                        false
                    )
                },
                onDownload = { streamInfo ->
                    DownloadDialog(this, streamInfo).show(supportFragmentManager, "downloadDialog")
                },
                onShare = { title, url ->
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, title)
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    startActivity(Intent.createChooser(shareIntent, "Compartir video"))
                },
                onOpenDownloads = {
                    startActivity(Intent(this, DownloadActivity::class.java))
                },
                onOpenAdvancedSettings = {
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            )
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
