package com.juhao.murexide.ui.community.detail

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
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.theme.MurexideTheme
import kotlinx.coroutines.launch

class PostDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val postId = resolvePostId()
        if (postId <= 0) {
            Toast.makeText(this, "无效的文章ID", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        lifecycleScope.launch {
            val app = application as? MyApplication
            app?.awaitStartup()
            app?.checkAppLock(this@PostDetailActivity)
            if (isFinishing || isDestroyed) return@launch
            val viewModel: PostDetailViewModel by viewModels {
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        return PostDetailViewModel(
                            accountStorage = AccountStorage.getInstance(this@PostDetailActivity),
                            postId = postId
                        ) as T
                    }
                }
            }

            setContent {
                MurexideTheme {
                    val settingsStorage = remember { SettingsStorage(this@PostDetailActivity) }
                    val bigScreenEnabled = settingsStorage.bigScreenFlow.collectAsStateWithLifecycle(initialValue = true).value
                    val bigScreenMode = LocalConfiguration.current.screenWidthDp >= 600 && bigScreenEnabled
                    PostDetailScreen(
                        onBackClick = { finish() },
                        viewModel = viewModel,
                        bigScreenMode = bigScreenMode
                    )
                }
            }
        }
    }

    private fun resolvePostId(): Int {
        val extraId = intent.getIntExtra(EXTRA_POST_ID, -1)
        if (extraId > 0) return extraId

        val data = intent.data ?: return -1

        data.getQueryParameter("id")?.toIntOrNull()?.let { return it }

        val pathSegments = data.pathSegments.orEmpty()
        val pIndex = pathSegments.indexOf("p")
        if (pIndex >= 0 && pIndex + 1 < pathSegments.size) {
            pathSegments[pIndex + 1].toIntOrNull()?.let { return it }
        }

        data.lastPathSegment?.toIntOrNull()?.let { return it }

        return -1
    }

    companion object {
        const val EXTRA_POST_ID = "post_id"

        fun start(context: Context, postId: Int) {
            val intent = Intent(context, PostDetailActivity::class.java).apply {
                putExtra(EXTRA_POST_ID, postId)
                if (context !is ComponentActivity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }
}
