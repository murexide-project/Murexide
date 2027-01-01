package com.juhao.murexide.ui.conversationdetail

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.UserAccount
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.theme.MurexideTheme
import kotlinx.coroutines.launch

class DiskActivity : ComponentActivity() {
    private val accountState = mutableStateOf<UserAccount?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        val canManage = intent.getBooleanExtra(EXTRA_CAN_MANAGE, false)

        setContent {
            MurexideTheme {
                val account = accountState.value
                if (account == null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }
                } else {
                    val diskViewModel: DiskViewModel = viewModel(
                        key = "disk_${account.id}_$chatId",
                        factory = remember(account.id, account.token, chatId, canManage) {
                            object : ViewModelProvider.Factory {
                                @Suppress("UNCHECKED_CAST")
                                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                                    DiskViewModel(
                                        token = account.token,
                                        chatId = chatId,
                                        initialCanManage = canManage,
                                        initialCurrentUserId = account.id
                                    ) as T
                            }
                        }
                    )
                    DiskScreen(
                        viewModel = diskViewModel,
                        onBack = { finish() }
                    )
                }
            }
        }

        lifecycleScope.launch {
            val account = AccountStorage.getInstance(this@DiskActivity).getCurrentUserInfo()
            if (account == null || account.token.isBlank()) {
                finish()
                return@launch
            }
            accountState.value = account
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
