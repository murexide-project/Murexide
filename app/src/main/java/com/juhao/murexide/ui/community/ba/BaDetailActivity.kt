package com.juhao.murexide.ui.community.ba

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.juhao.murexide.MyApplication
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.ui.theme.MurexideTheme
import kotlinx.coroutines.launch

class BaDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val baId = resolveBaId()
        if (baId <= 0) {
            Toast.makeText(this, "无效的分区ID", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        lifecycleScope.launch {
            val app = application as? MyApplication
            app?.awaitStartup()
            app?.checkAppLock(this@BaDetailActivity)
            if (isFinishing || isDestroyed) return@launch
            val viewModel: BaDetailViewModel by viewModels {
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return BaDetailViewModel(
                            accountStorage = AccountStorage.getInstance(this@BaDetailActivity),
                            baId = baId
                        ) as T
                    }
                }
            }

            setContent {
                MurexideTheme {
                    val settingsStorage = remember { SettingsStorage(this@BaDetailActivity) }
                    val bigScreenEnabled = settingsStorage.bigScreenFlow.collectAsStateWithLifecycle(initialValue = true).value
                    val bigScreenMode = LocalConfiguration.current.screenWidthDp >= 600 && bigScreenEnabled
                    BaDetailScreen(
                        bigScreenMode = bigScreenMode,
                        onBackClick = { finish() },
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    private fun resolveBaId(): Int {
        val extraId = intent.getIntExtra(EXTRA_BA_ID, -1)
        if (extraId > 0) return extraId

        // yunhu://alley-detail?id=xxx
        intent.data?.getQueryParameter("id")?.toIntOrNull()?.let { return it }

        return -1
    }

    companion object {
        const val EXTRA_BA_ID = "ba_id"

        fun start(context: Context, baId: Int) {
            val intent = Intent(context, BaDetailActivity::class.java).apply {
                putExtra(EXTRA_BA_ID, baId)
                if (context !is ComponentActivity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }
}
