package com.juhao.murexide.ui.theme

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.MaterialOutline
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.highlight.Highlight

val LocalMaterialOutline = staticCompositionLocalOf { MaterialOutline.STROKE }

@Composable
fun Modifier.materialOutline(shape: Shape): Modifier = when (LocalMaterialOutline.current) {
    MaterialOutline.STROKE -> border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.surfaceBright,
        shape = shape
    )
    MaterialOutline.LIQUID -> if (LocalAdvancedMaterialsEnabled.current) {
        drawBackdrop(
            backdrop = emptyBackdrop(),
            shape = { shape },
            effects = {},
            highlight = { Highlight.Default },
            shadow = null,
            onDrawBackdrop = {}
        )
    } else {
        this
    }
    MaterialOutline.NONE -> this
}
