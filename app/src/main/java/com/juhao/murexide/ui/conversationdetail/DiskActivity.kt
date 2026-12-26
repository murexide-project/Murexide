package com.juhao.murexide.ui.conversationdetail

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.theme.MurexideTheme
import kotlinx.coroutines.launch

class DiskActivity : ComponentActivity() {
    private var token: String = ""
    private var chatId: String = ""
    private var canManage: Boolean = false
    private val tokenState = mutableStateOf<String?>(null)

    private val viewModel: DiskViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DiskViewModel(token, chatId) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        canManage = intent.getBooleanExtra(EXTRA_CAN_MANAGE, false)
        setContent {
            MurexideTheme {
                val loadedToken = tokenState.value
                if (loadedToken == null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                } else {
                    DiskScreen(
                        viewModel = viewModel,
                        token = loadedToken,
                        canManage = canManage,
                        onBack = { finish() }
                    )
                }
            }
        }
        lifecycleScope.launch {
            token = AccountStorage.getInstance(this@DiskActivity).getCurrentToken().orEmpty()
            tokenState.value = token
        }
    }

    companion object {
        private const val EXTRA_CHAT_ID = "chat_id"
        private const val EXTRA_CAN_MANAGE = "can_manage"

        fun start(context: Context, chatId: String, canManage: Boolean) {
            context.startActivity(
                Intent(context, DiskActivity::class.java)
                    .putExtra(EXTRA_CHAT_ID, chatId)
                    .putExtra(EXTRA_CAN_MANAGE, canManage)
            )
        }
    }
}
