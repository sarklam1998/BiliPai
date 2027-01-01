package com.android.bilipai.tv.ui

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.tv.material3.MaterialTheme

@Composable
internal fun Modifier.tvPanel(
    shape: Shape,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
): Modifier = clip(shape).background(containerColor.copy(alpha = 1f))
