package com.juhao.murexide.ui.lock

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.theme.MurexideTheme
import kotlinx.coroutines.launch

class GateActivity : ComponentActivity() {

    private lateinit var storage: SettingsStorage
    private var passing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        storage = SettingsStorage(this)
        AppLockState.gateVisible = true

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!AppLockState.unlocked) {
                    moveTaskToBack(true)
                }
            }
        })

        setContent {
            MurexideTheme {
                GateContent(
                    storage = storage,
                    onPass = {
                        if (!passing) {
                            passing = true
                            AppLockState.unlocked = true
                            finish()
                        }
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) AppLockState.gateVisible = false
    }

    companion object {
        fun intentFor(context: Context): Intent =
            Intent(context, GateActivity::class.java).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
    }
}

@Composable
private fun GateContent(
    storage: SettingsStorage,
    onPass: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    val pinState = rememberTextFieldState()
    val pin = pinState.text.toString()
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val lockEnabled = storage.getAppLockEnabled()
        enabled = lockEnabled
        if (!lockEnabled || AppLockState.unlocked) {
            onPass()
        }
    }

    val ready = enabled
    if (ready == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }
    if (!ready) return

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = "应用已锁定",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "请输入应用锁密码以继续",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(32.dp))

                OutlinedSecureTextField(
                    state = pinState,
                    inputTransformation = {
                        val filtered = asCharSequence().filter { it.isDigit() }.take(12)
                        if (asCharSequence().toString() != filtered.toString()) {
                            replace(0, length, filtered)
                        }
                        error = null
                    },
                    label = { Text("密码") },
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        if (pin.length < 4 || checking) return@Button
                        checking = true
                        scope.launch {
                            val ok = storage.verifyAppLockPin(pin)
                            checking = false
                            if (ok) {
                                onPass()
                            } else {
                                error = "密码错误"
                                pinState.clearText()
                            }
                        }
                    },
                    enabled = pin.length >= 4 && !checking,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (checking) "验证中…" else "解锁")
                }
            }
        }
    }
}