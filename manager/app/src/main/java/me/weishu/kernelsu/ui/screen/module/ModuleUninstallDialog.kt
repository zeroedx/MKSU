package me.weishu.kernelsu.ui.screen.module

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ui.util.LocalPageBackdrop
import me.weishu.kernelsu.ui.util.moduleCleanupCandidates
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.CheckboxLocation
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ModuleUninstallDialog(
    moduleId: String,
    state: ModuleConfirmDialogState,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    var scanning by remember(moduleId) { mutableStateOf(true) }
    var entries by remember(moduleId) { mutableStateOf<List<String>?>(null) }
    // Keep exclusions across recreation even if a fresh scan returns updated tokens.
    var excluded by rememberSaveable(moduleId) { mutableStateOf(arrayListOf<String>()) }
    val selected = entries.orEmpty().filterNot { it.substringBefore(':') in excluded }
    LaunchedEffect(moduleId) {
        entries = withContext(Dispatchers.IO) {
            runCatching { moduleCleanupCandidates(moduleId) }.getOrNull()
        }
        scanning = false
    }

    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = true,
        title = state.title,
        onDismissRequest = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(
                    modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(state.content.orEmpty())
                    when {
                        scanning -> Text(stringResource(R.string.module_cleanup_scanning))
                        entries == null -> Text(stringResource(R.string.module_cleanup_unavailable))
                        !entries.isNullOrEmpty() -> {
                            Text(stringResource(R.string.module_cleanup_hint))
                            for (token in entries.orEmpty()) {
                                val path = token.substringBefore(':')
                                CheckboxPreference(
                                    title = path,
                                    summary = stringResource(
                                        if (token.endsWith(":install")) R.string.module_cleanup_added
                                        else R.string.module_cleanup_id_match
                                    ),
                                    insideMargin = PaddingValues(vertical = 8.dp),
                                    checkboxLocation = CheckboxLocation.End,
                                    checked = path !in excluded,
                                    onCheckedChange = { checked ->
                                        excluded = ArrayList(excluded).apply {
                                            if (checked) remove(path) else if (path !in this) add(path)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                if (!entries.isNullOrEmpty()) {
                    Text(stringResource(R.string.module_cleanup_count, selected.size, entries.orEmpty().size))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                        Text(stringResource(android.R.string.cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        enabled = !scanning,
                        onClick = { onConfirm(selected) },
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f),
                    ) {
                        val label = when {
                            selected.isNotEmpty() -> R.string.module_cleanup_confirm
                            scanning || entries?.isEmpty() == true -> R.string.uninstall
                            else -> R.string.module_cleanup_skip
                        }
                        Text(stringResource(label), style = MiuixTheme.textStyles.button)
                    }
                }
            }
        },
    )
}
