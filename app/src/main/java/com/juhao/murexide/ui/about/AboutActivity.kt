package com.juhao.murexide.ui.about

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.juhao.murexide.ui.theme.MurexideTheme

class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MurexideTheme {
                AboutScreen(
                    onBack = { onBackPressedDispatcher.onBackPressed() },
                    onOpenDeveloperOptions = {
                        startActivity(
                            android.content.Intent(this, com.juhao.murexide.ui.settings.SettingsActivity::class.java)
                                .putExtra("page", 10)
                        )
                    }
                )
            }
        }
    }
}