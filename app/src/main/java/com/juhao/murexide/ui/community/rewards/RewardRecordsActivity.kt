package com.juhao.murexide.ui.community.rewards

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.ui.theme.MurexideTheme

class RewardRecordsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val viewModel: RewardRecordsViewModel by viewModels {
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return RewardRecordsViewModel(
                        AccountStorage.getInstance(this@RewardRecordsActivity)
                    ) as T
                }
            }
        }

        setContent {
            MurexideTheme {
                RewardRecordsScreen(
                    onBackClick = { finish() },
                    viewModel = viewModel
                )
            }
        }
    }

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, RewardRecordsActivity::class.java).apply {
                if (context !is ComponentActivity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }
}
