package me.weishu.kernelsu.ui.screen.flash

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.Natives
import me.weishu.kernelsu.R
import me.weishu.kernelsu.data.repository.isSmartRebootEnabled
import me.weishu.kernelsu.ui.component.dialog.rememberSmartReboot
import me.weishu.kernelsu.ui.navigation3.LocalNavigator
import me.weishu.kernelsu.ui.util.reboot

@Composable
fun FlashScreen(
    flashIt: FlashIt,
    onBackEnabledChange: (Boolean) -> Unit,
    onModuleFlashFinished: () -> Unit,
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    val logContent = remember { StringBuilder() }
    var showRebootAction by rememberSaveable { mutableStateOf(false) }
    var flashingStatus by rememberSaveable { mutableStateOf(FlashingStatus.FLASHING) }
    var actionInProgress by rememberSaveable { mutableStateOf(false) }
    val needJailbreakWarning = flashIt is FlashIt.FlashBoot && Natives.isLateLoadMode
    val showRebootOptions = rememberSmartReboot()
    val smartReboot = flashIt is FlashIt.FlashModules && isSmartRebootEnabled()
    var flashingEnabled by rememberSaveable { mutableStateOf(!needJailbreakWarning) }
    var warningDismissed by remember { mutableStateOf(false) }
    val backEnabled = flashingStatus != FlashingStatus.FLASHING

    fun isWarningPending() = needJailbreakWarning && !flashingEnabled && !warningDismissed

    SideEffect { onBackEnabledChange(backEnabled) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = !backEnabled,
        onBackCompleted = {},
    )

    fun showMessage(message: String) {
        scope.launch {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    FlashEffect(
        flashIt = flashIt,
        text = text,
        logContent = logContent,
        onTextUpdate = { text = it },
        onShowRebootChange = { showRebootAction = it },
        onFlashingStatusChange = { status ->
            flashingStatus = status
            if (flashIt is FlashIt.FlashModules) onModuleFlashFinished()
        },
        enabled = flashingEnabled,
    )

    val state = FlashUiState(
        text = text,
        showRebootAction = showRebootAction,
        flashingStatus = flashingStatus,
        showJailbreakWarning = isWarningPending(),
        rebootLabelRes = if (smartReboot) R.string.settings_soft_reboot else R.string.reboot,
        actionInProgress = actionInProgress,
    )
    val actions = FlashScreenActions(
        onBack = dropUnlessResumed { if (backEnabled) navigator.pop() },
        onSaveLog = saveLog(logContent, scope) { showMessage(it) },
        onReboot = {
            if (smartReboot) {
                showRebootOptions()
            } else {
                actionInProgress = true
                scope.launch { withContext(Dispatchers.IO) { reboot() } }
            }
        },
        onClose = dropUnlessResumed { navigator.pop() },
        onConfirmJailbreakWarning = { if (isWarningPending()) flashingEnabled = true },
        onDismissJailbreakWarning = dropUnlessResumed {
            if (isWarningPending()) {
                warningDismissed = true
                navigator.pop()
            }
        },
    )

    FlashScreenMiuix(state, actions)
}
