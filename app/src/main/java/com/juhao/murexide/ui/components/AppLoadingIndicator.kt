package com.juhao.murexide.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.LoadingIndicatorStyle

val LocalLoadingIndicatorStyle = staticCompositionLocalOf { LoadingIndicatorStyle.CONTAINED }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = Color.Transparent,
    style: LoadingIndicatorStyle = LocalLoadingIndicatorStyle.current
) {
    when (style) {
        LoadingIndicatorStyle.CONTAINED -> ContainedLoadingIndicator(
            modifier = modifier.size(40.dp),
            indicatorColor = color,
            containerColor = color.copy(alpha = color.alpha * 0.12f)
        )
        LoadingIndicatorStyle.CIRCULAR -> CircularProgressIndicator(
            modifier = modifier.size(40.dp),
            color = color,
            strokeWidth = strokeWidth,
            trackColor = trackColor
        )
        LoadingIndicatorStyle.WAVY -> {
            val stroke = Stroke(
                width = with(LocalDensity.current) { strokeWidth.toPx() },
                cap = StrokeCap.Round
            )
            CircularWavyProgressIndicator(
                modifier = modifier.size(40.dp),
                color = color,
                trackColor = trackColor,
                stroke = stroke,
                trackStroke = stroke
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppLoadingIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 4.dp,
    trackColor: Color = Color.Transparent,
    style: LoadingIndicatorStyle = LocalLoadingIndicatorStyle.current
) {
    when (style) {
        LoadingIndicatorStyle.CONTAINED -> ContainedLoadingIndicator(
            progress = progress,
            modifier = modifier.size(40.dp),
            indicatorColor = color,
            containerColor = color.copy(alpha = color.alpha * 0.12f)
        )
        LoadingIndicatorStyle.CIRCULAR -> CircularProgressIndicator(
            progress = progress,
            modifier = modifier.size(40.dp),
            color = color,
            strokeWidth = strokeWidth,
            trackColor = trackColor
        )
        LoadingIndicatorStyle.WAVY -> {
            val stroke = Stroke(
                width = with(LocalDensity.current) { strokeWidth.toPx() },
                cap = StrokeCap.Round
            )
            CircularWavyProgressIndicator(
                progress = {
                    progress().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                },
                modifier = modifier.size(40.dp),
                color = color,
                trackColor = trackColor,
                stroke = stroke,
                trackStroke = stroke
            )
        }
    }
}
