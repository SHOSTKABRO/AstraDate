package com.astradate.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Размеры экрана: по ним карта и отступы подстраиваются, чтобы всё умещалось без прокрутки
class Ui(val avail: Dp, val width: Dp) {
    val compact: Boolean get() = avail < 700.dp

    // Сторона карты: сколько места остаётся после всего остального («reserved»), но не шире карточки
    fun chartSide(reserved: Dp, min: Dp = 150.dp): Dp =
        minOf(width - 84.dp, (avail - reserved).coerceAtLeast(min))
}

val LocalUi = compositionLocalOf { Ui(800.dp, 360.dp) }

@Composable
fun rememberUi(): Ui {
    val cfg = LocalConfiguration.current
    val density = LocalDensity.current
    val insets = WindowInsets.safeDrawing
    val top = insets.getTop(density)
    val bottom = insets.getBottom(density)
    return Ui(cfg.screenHeightDp.dp - with(density) { (top + bottom).toDp() }, cfg.screenWidthDp.dp)
}