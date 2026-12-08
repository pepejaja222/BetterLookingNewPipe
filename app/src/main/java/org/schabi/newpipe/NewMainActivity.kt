package org.schabi.newpipe

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.ui.screens.MainScreen
import org.schabi.newpipe.ui.theme.NewPipeTheme

class NewMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NewPipeTheme {
                MainScreen(
                    onOpenVideo = { videoUrl ->
                        val intent = Intent(this, RouterActivity::class.java).apply {
                            action = Intent.ACTION_VIEW
                            data = Uri.parse(videoUrl)
                        }
                        startActivity(intent)
                    },
                    onOpenSettings = {
                        startActivity(Intent(this, SettingsActivity::class.java))
                    },
                    onOpenClassicApp = {
                        startActivity(Intent(this, MainActivity::class.java))
                    }
                )
            }
        }
    }
}
