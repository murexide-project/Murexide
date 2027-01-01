package com.juhao.murexide.ui.chat

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.juhao.murexide.ui.theme.MurexideTheme

class ImageEditActivity : ComponentActivity() {
    companion object {
        const val EXTRA_URIS = "image_edit_uris"
        const val EXTRA_RESULT_URIS = "image_edit_result_uris"

        fun intent(context: Context, uris: List<Uri>): Intent = Intent(context, ImageEditActivity::class.java).apply {
            putParcelableArrayListExtra(EXTRA_URIS, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (uris.isNotEmpty()) {
                clipData = android.content.ClipData.newUri(context.contentResolver, "selected_images", uris.first()).also { clip ->
                    uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
                }
            }
        }

        fun start(context: Context, uris: List<Uri>) {
            context.startActivity(intent(context, uris))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val uris = IntentCompat.getParcelableArrayListExtra(intent, EXTRA_URIS, Uri::class.java).orEmpty()
        if (uris.isEmpty()) {
            finish()
            return
        }
        setContent {
            MurexideTheme {
                ImageEditScreen(
                    initialUris = uris,
                    onBack = { finish() },
                    onConfirm = { resultUris ->
                        val result = Intent().apply {
                            putParcelableArrayListExtra(EXTRA_RESULT_URIS, ArrayList(resultUris))
                            data = resultUris.firstOrNull()
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            if (resultUris.isNotEmpty()) {
                                clipData = android.content.ClipData.newUri(
                                    contentResolver,
                                    "edited_images",
                                    resultUris.first()
                                ).also { clip ->
                                    resultUris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
                                }
                            }
                        }
                        setResult(Activity.RESULT_OK, result)
                        finish()
                    }
                )
            }
        }
    }
}
