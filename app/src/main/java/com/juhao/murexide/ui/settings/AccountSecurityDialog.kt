package com.juhao.murexide.ui.settings
import com.juhao.murexide.ui.components.AppOutlinedTextField

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Patterns
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.juhao.murexide.data.CaptchaData
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.repository.AuthRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class AccountSecurityAction(val id: String, val title: String) {
    Password("account_password", "修改密码"),
    Email("account_email", "修改邮箱"),
    Phone("account_phone", "修改手机号"),
    BindEmail("account_bind_email", "绑定邮箱")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountSecurityDialog(
    action: AccountSecurityAction,
    currentEmail: String,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { AuthRepository() }
    val storage = remember { AccountStorage.getInstance(context.applicationContext) }
    var token by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(if (action == AccountSecurityAction.Password) currentEmail else "") }
    var verificationCode by remember { mutableStateOf("") }
    val passwordState = remember { TextFieldState() }
    val confirmPasswordState = remember { TextFieldState() }
    val password = passwordState.text.toString()
    val confirmPassword = confirmPasswordState.text.toString()
    var captcha by remember { mutableStateOf<CaptchaData?>(null) }
    var captchaCode by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableIntStateOf(0) }
    val isPhone = action == AccountSecurityAction.Phone
    val isPassword = action == AccountSecurityAction.Password
    val normalizedTarget = target.trim()
    val validTarget = if (isPhone) {
        normalizedTarget.matches(Regex("^\\+?[0-9]{6,15}$"))
    } else {
        Patterns.EMAIL_ADDRESS.matcher(normalizedTarget).matches()
    }
    val bitmap = remember(captcha?.b64s) {
        captcha?.b64s?.let { image ->
            runCatching {
                val bytes = Base64.decode(image.substringAfterLast(","), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
    }

    LaunchedEffect(Unit) {
        token = storage.getCurrentToken().orEmpty()
        if (token.isBlank()) {
            error = "当前账号未登录，请重新登录"
        }
        busy = false
    }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown--
        }
    }

    fun requestCaptcha() {
        busy = true
        error = null
        captcha = null
        captchaCode = ""
        scope.launch {
            repository.getCaptcha()
                .onSuccess { captcha = it }
                .onFailure { error = it.message ?: "获取图形验证码失败" }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(action.title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    when (action) {
                        AccountSecurityAction.Password -> "使用已绑定邮箱接收验证码并设置新密码；未绑定邮箱请先绑定。"
                        AccountSecurityAction.Phone -> "请输入新手机号，验证码将发送至该号码。"
                        AccountSecurityAction.Email -> "请输入新邮箱，验证码将发送至该邮箱。"
                        AccountSecurityAction.BindEmail -> "请输入要绑定的邮箱并完成验证。"
                    }
                )
                AppOutlinedTextField(
                    value = target,
                    onValueChange = {
                        target = it
                        verificationCode = ""
                        captcha = null
                        captchaCode = ""
                        countdown = 0
                        error = null
                    },
                    readOnly = isPassword,
                    label = { Text(if (isPhone) "新手机号" else if (isPassword) "已绑定邮箱" else "邮箱") },
                    keyboardOptions = KeyboardOptions(keyboardType = if (isPhone) KeyboardType.Phone else KeyboardType.Email),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                AppOutlinedTextField(
                    value = verificationCode,
                    onValueChange = { verificationCode = it },
                    label = { Text(if (isPhone) "短信验证码" else "邮箱验证码") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    onClick = { requestCaptcha() },
                    enabled = !busy && token.isNotBlank() && validTarget && countdown == 0
                ) {
                    Text(if (countdown > 0) "${countdown} 秒后重发" else "获取验证码")
                }
                captcha?.let { challenge ->
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "图形验证码",
                            modifier = Modifier.fillMaxWidth().height(80.dp)
                        )
                    } else {
                        Text("验证码图片加载失败，请换一张", color = MaterialTheme.colorScheme.error)
                    }
                    AppOutlinedTextField(
                        value = captchaCode,
                        onValueChange = { captchaCode = it },
                        label = { Text("图形验证码") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row {
                        TextButton(onClick = { requestCaptcha() }, enabled = !busy) { Text("换一张") }
                        TextButton(
                            enabled = !busy && bitmap != null && captchaCode.isNotBlank() && validTarget,
                            onClick = {
                                busy = true
                                error = null
                                scope.launch {
                                    val result = if (isPhone) {
                                        repository.sendSmsCode(normalizedTarget, captchaCode.trim(), challenge.id)
                                    } else {
                                        repository.sendEmailCode(normalizedTarget, captchaCode.trim(), challenge.id, isPassword)
                                    }
                                    result.onSuccess {
                                        captcha = null
                                        captchaCode = ""
                                        countdown = 60
                                        Toast.makeText(context, "验证码已发送", Toast.LENGTH_SHORT).show()
                                    }.onFailure {
                                        error = it.message ?: "发送验证码失败"
                                        captcha = null
                                        captchaCode = ""
                                    }
                                    busy = false
                                }
                            }
                        ) { Text("验证并发送") }
                    }
                }
                if (isPassword) {
                    OutlinedSecureTextField(
                        state = passwordState,
                        label = { Text("新密码") },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedSecureTextField(
                        state = confirmPasswordState,
                        label = { Text("确认新密码") },
                        isError = confirmPassword.isNotEmpty() && password != confirmPassword,
                        supportingText = {
                            if (confirmPassword.isNotEmpty() && password != confirmPassword) Text("两次密码不一致")
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && token.isNotBlank() && validTarget && verificationCode.isNotBlank() &&
                    (!isPassword || (password.isNotBlank() && password == confirmPassword)),
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val result = when (action) {
                            AccountSecurityAction.Password -> repository.changePassword(normalizedTarget, verificationCode.trim(), password)
                            AccountSecurityAction.Email -> repository.changeEmail(token, normalizedTarget, verificationCode.trim())
                            AccountSecurityAction.Phone -> repository.changePhone(token, normalizedTarget, verificationCode.trim())
                            AccountSecurityAction.BindEmail -> repository.bindEmail(token, normalizedTarget, verificationCode.trim())
                        }
                        busy = false
                        result.onSuccess {
                            onSuccess(normalizedTarget)
                            Toast.makeText(context, "${action.title}成功", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }.onFailure { error = it.message ?: "${action.title}失败" }
                    }
                }
            ) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        }
    )
}
