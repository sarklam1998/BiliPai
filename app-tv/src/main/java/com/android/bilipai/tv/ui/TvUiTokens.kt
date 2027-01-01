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

internal val LocalTvSimpleEffects = staticCompositionLocalOf { false }
internal val LocalTvInteractive = staticCompositionLocalOf { true }

internal object TvUiTokens {
    val pagePadding = AppSpacingTokens.DoubleExtraLarge
    val homeGridGap = 13.dp
    val gridPadding = 20.dp
    val cardGap = 13.dp
    val cardPadding = 9.dp
    val minimumButtonHeight = 36.dp
    val focusBorderWidth = 2.dp
    val progressTrackHeight = 6.dp
    val focusedProgressTrackHeight = 10.dp
    val progressThumbSize = 20.dp
    const val focusedCardScale = 1.025f

    fun shape(level: ContainerLevel) = RoundedCornerShape(
        (AppShapeTokens.baseCornerDp(level) * AppShapeTokens.MaterialCornerRadiusScale).dp
    )

    val buttonShape = RoundedCornerShape(50)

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
        titleLarge = AppTextStyles.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp),
        titleMedium = AppTextStyles.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall = AppTextStyles.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = AppTextStyles.bodyLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
        bodyMedium = AppTextStyles.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = AppTextStyles.bodySmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = AppTextStyles.labelLarge.copy(fontSize = 16.sp, lineHeight = 22.sp),
        labelMedium = AppTextStyles.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = AppTextStyles.labelSmall.copy(fontSize = 14.sp, lineHeight = 20.sp),
    )
}
