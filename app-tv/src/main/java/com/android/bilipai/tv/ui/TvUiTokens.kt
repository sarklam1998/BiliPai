package com.android.bilipai.tv.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Typography
import androidx.tv.material3.Shapes
import com.android.purebilibili.core.theme.AppTextStyles
import com.android.purebilibili.core.ui.AppShapeTokens
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.ContainerLevel

internal class TvFocusReturnTarget { var requester by mutableStateOf<FocusRequester?>(null) }
internal val LocalTvReturnTarget = staticCompositionLocalOf<TvFocusReturnTarget?> { null }

internal val LocalTvReduceMotion = staticCompositionLocalOf { false }

internal val LocalTvBackdropUrl = staticCompositionLocalOf<String?> { null }

internal val LocalTvSimpleEffects = staticCompositionLocalOf { false }
internal val LocalTvInteractive = staticCompositionLocalOf { true }

internal object TvUiTokens {
    val pagePadding = AppSpacingTokens.DoubleExtraLarge
    val homeGridGap = 10.dp
    val gridPadding = 14.dp
    val cardGap = 14.dp
    val cardPadding = 9.dp
    val minimumButtonHeight = 48.dp
    val focusBorderWidth = 3.dp
    val progressTrackHeight = 6.dp
    val focusedProgressTrackHeight = 10.dp
    val progressThumbSize = 20.dp
    const val focusedCardScale = 1.04f

    fun shape(level: ContainerLevel) = RoundedCornerShape(
        (AppShapeTokens.baseCornerDp(level) * AppShapeTokens.MaterialCornerRadiusScale).dp
    )

    val buttonShape = RoundedCornerShape(12.dp)

    val shapes = Shapes(
        extraSmall = RoundedCornerShape(AppShapeTokens.MaterialExtraSmall),
        small = RoundedCornerShape(AppShapeTokens.MaterialSmall),
        medium = RoundedCornerShape(AppShapeTokens.MaterialMedium),
        large = RoundedCornerShape(AppShapeTokens.MaterialLarge),
        extraLarge = RoundedCornerShape(AppShapeTokens.MaterialExtraLarge),
    )

    val typography = Typography(
        displayLarge = AppTextStyles.displayLarge,
        displayMedium = AppTextStyles.displayMedium,
        displaySmall = AppTextStyles.displaySmall,
        headlineLarge = AppTextStyles.headlineLarge,
        headlineMedium = AppTextStyles.headlineMedium.copy(fontSize = 30.sp, lineHeight = 38.sp),
        headlineSmall = AppTextStyles.headlineSmall,
        titleLarge = AppTextStyles.titleLarge.copy(fontSize = 24.sp, lineHeight = 32.sp),
        titleMedium = AppTextStyles.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp),
        titleSmall = AppTextStyles.titleSmall.copy(fontSize = 16.sp, lineHeight = 24.sp),
        bodyLarge = AppTextStyles.bodyLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
        bodyMedium = AppTextStyles.bodyMedium.copy(fontSize = 16.sp, lineHeight = 24.sp),
        bodySmall = AppTextStyles.bodySmall.copy(fontSize = 16.sp, lineHeight = 24.sp),
        labelLarge = AppTextStyles.labelLarge.copy(fontSize = 18.sp, lineHeight = 26.sp),
        labelMedium = AppTextStyles.labelMedium.copy(fontSize = 16.sp, lineHeight = 24.sp),
        labelSmall = AppTextStyles.labelSmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
    )
}
