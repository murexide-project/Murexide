package com.juhao.murexide.ui.onboarding

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.juhao.murexide.MainActivity
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.theme.MurexideTheme
import kotlinx.coroutines.launch

class OnboardingActivity : ComponentActivity() {
    private var isCompleting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsStorage = SettingsStorage(this)

        setContent {
            MurexideTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    OnboardingScreen(
                        onFinish = { complete(settingsStorage) }
                    )
                }
            }
        }
    }

    private fun complete(settingsStorage: SettingsStorage) {
        if (isCompleting) return
        isCompleting = true
        lifecycleScope.launch {
            settingsStorage.setOnboardingCompleted(true)
            startActivity(Intent(this@OnboardingActivity, MainActivity::class.java))
            finish()
        }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, OnboardingActivity::class.java))
        }
    }
}
