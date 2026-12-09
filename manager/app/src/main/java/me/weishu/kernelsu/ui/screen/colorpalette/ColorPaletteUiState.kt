package me.weishu.kernelsu.ui.screen.colorpalette

import androidx.compose.runtime.Immutable
import me.weishu.kernelsu.ui.screen.settings.SettingsUiState

@Immutable
data class ColorPaletteUiState(
    val uiState: SettingsUiState,
)

@Immutable
data class ColorPaletteScreenActions(
    val onBack: () -> Unit,
    val onSetThemeMode: (Int) -> Unit,
    val onSetEnableBlur: (Boolean) -> Unit,
    val onSetEnableFloatingBottomBar: (Boolean) -> Unit,
    val onSetEnableFloatingBottomBarBlur: (Boolean) -> Unit,
    val onSetEnableNavigationBadge: (Boolean) -> Unit,
    val onSetEnablePredictiveBack: (Boolean) -> Unit,
    val onSetPredictiveBackAnimation: (String) -> Unit,
    val onSetShowMoreModuleInfo: (Boolean) -> Unit,
    val onSetSimpleMode: (Boolean) -> Unit,
    val onSetEnableSwipeDismiss: (Boolean) -> Unit,
    val onSetPagerInterceptionMode: (Int) -> Unit,
    val onSetPageScale: (Float) -> Unit,
    val onSetModuleDescriptionMaxLines: (Int) -> Unit,
)
