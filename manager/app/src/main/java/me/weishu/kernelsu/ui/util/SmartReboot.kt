package me.weishu.kernelsu.ui.util

import android.content.Context
import android.provider.Settings
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ksuApp

internal enum class RebootLevel { SOFT, RECOMMENDED, REQUIRED }

internal enum class RebootReason(val level: RebootLevel, val label: Int) {
    SOFT(RebootLevel.SOFT, R.string.smart_soft),
    UNKNOWN(RebootLevel.RECOMMENDED, R.string.smart_unknown),
    POLICY(RebootLevel.RECOMMENDED, R.string.smart_policy),
    KERNEL(RebootLevel.RECOMMENDED, R.string.smart_kernel),
    IMAGE(RebootLevel.RECOMMENDED, R.string.smart_image),
    EARLY(RebootLevel.REQUIRED, R.string.smart_early),
    DECLARED(RebootLevel.REQUIRED, R.string.smart_declared),
}

// ksud keeps update/remove markers, but a toggle only changes the disable marker.
// Remember the original state across manager restarts, until Android boots again.
private val changes get() = ksuApp.getSharedPreferences("module_toggles", Context.MODE_PRIVATE)
private val bootCount get() = Settings.Global.getInt(ksuApp.contentResolver, Settings.Global.BOOT_COUNT, -1)

@Synchronized
internal fun recordModuleToggle(id: String, enabled: Boolean) {
    val boot = bootCount
    val key = "module:$id"
    val prefs = changes
    val sameBoot = prefs.getInt("boot", -2) == boot
    val original = if (sameBoot) prefs.getBoolean(key, !enabled) else !enabled
    prefs.edit().apply {
        if (!sameBoot) clear()
        putInt("boot", boot)
        if (enabled == original) remove(key) else putBoolean(key, original)
    }.apply()
}

internal fun checkModuleChanges(): Map<String, RebootReason> = runCatching {
    val boot = bootCount
    val prefs = changes
    val ids = if (boot == prefs.getInt("boot", -2)) {
        prefs.all.keys.filter { it.startsWith("module:") }.map { it.removePrefix("module:") }
    } else emptyList()
    val script = ksuApp.assets.open("reboot-check.sh").bufferedReader().use { it.readText() }
    val args = ids.joinToString(" ") { it.shellQuote() }
    val command = "ASH_STANDALONE=1 /system/bin/timeout 8 /data/adb/ksu/bin/busybox sh -c ${script.shellQuote()} check /data/adb $args"
    val result = getRootShell().newJob().add(command).to(ArrayList<String>(), null).exec()
    check(result.isSuccess)
    val reasons = RebootReason.entries.associateBy { it.name.lowercase() }
    buildMap<String, RebootReason> {
        for (line in result.out) {
            val id = line.substringBefore(' ')
            val reason = reasons[line.substringAfter(' ')] ?: RebootReason.UNKNOWN
            if (reason.ordinal > (get(id)?.ordinal ?: -1)) put(id, reason)
        }
        if (isEmpty() || boot < 0 || !keys.containsAll(ids)) put("?", RebootReason.UNKNOWN)
    }
}.getOrElse { mapOf("?" to RebootReason.UNKNOWN) }
