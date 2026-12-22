package me.weishu.kernelsu.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.Natives
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ui.util.LocalPageBackdrop
import me.weishu.kernelsu.ui.util.RebootLevel
import me.weishu.kernelsu.ui.util.RebootReason
import me.weishu.kernelsu.ui.util.checkModuleChanges
import me.weishu.kernelsu.ui.util.reboot
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

@Composable
internal fun rememberSmartReboot(): () -> Unit {
    val scope = rememberCoroutineScope()
    val loading = rememberLoadingDialog()
    var report by remember { mutableStateOf<Map<String, RebootReason>?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun restart(soft: Boolean) {
        if (busy) return
        busy = true
        report = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { reboot(if (soft) "soft_reboot" else "") }
            } finally {
                busy = false
            }
        }
    }

    report?.let { changes ->
        val level = changes.values.maxOf { it.level }
        val title = when (level) {
            RebootLevel.REQUIRED -> R.string.smart_required
            RebootLevel.RECOMMENDED -> R.string.smart_recommended
            RebootLevel.SOFT -> R.string.smart_prefer_soft
        }
        val preferSoft = level == RebootLevel.SOFT
        GlassDialog(
            backdrop = LocalPageBackdrop.current,
            show = true,
            title = stringResource(title),
            onDismissRequest = { report = null },
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for ((id, reason) in changes.entries.sortedByDescending { it.value.level }) {
                            Text("$id · " + stringResource(reason.label))
                        }
                        if (Natives.isLateLoadMode) Text(stringResource(R.string.jailbreak_reboot_warning))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassDialogButton(onClick = { restart(!preferSoft) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(if (preferSoft) R.string.smart_full else R.string.reboot_soft))
                        }
                        GlassDialogButton(
                            onClick = { restart(preferSoft) },
                            role = GlassDialogButtonRole.Primary,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(if (preferSoft) R.string.reboot_soft else R.string.smart_full))
                        }
                    }
                }
            }
        )
    }
    return {
        if (!busy && report == null) {
            busy = true
            scope.launch {
                try {
                    report = loading.withLoading { withContext(Dispatchers.IO) { checkModuleChanges() } }
                } finally {
                    busy = false
                }
            }
        }
    }
}
