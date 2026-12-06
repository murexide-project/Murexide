package com.juhao.murexide.ui.theme

import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.MaterialOutline

val LocalMaterialOutline = staticCompositionLocalOf { MaterialOutline.STROKE }

@Composable
fun Modifier.materialOutline(shape: Shape): Modifier = when (LocalMaterialOutline.current) {
    MaterialOutline.STROKE -> border(
        width = 1.dp,
        color = MaterialTheme.colorScheme.surfaceBright,
        shape = shape
    )
    MaterialOutline.LIQUID -> if (LocalAdvancedMaterialsEnabled.current) {
        liquidGlassOutline(
            shape = shape,
            lightSurface = MaterialTheme.colorScheme.surfaceContainer.luminance() > 0.5f
        )
    } else {
        this
    }
    MaterialOutline.NONE -> this
}
