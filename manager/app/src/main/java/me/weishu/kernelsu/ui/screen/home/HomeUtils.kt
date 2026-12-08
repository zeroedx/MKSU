package me.weishu.kernelsu.ui.screen.home

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.core.content.pm.PackageInfoCompat
import me.weishu.kernelsu.R
import me.weishu.kernelsu.ui.util.getSystemProperty

@Immutable
data class ManagerVersion(
    val versionName: String,
    val versionCode: Long
)

@Immutable
data class SystemInfo(
    val kernelVersion: String,
    val managerVersion: String,
    val deviceModel: String,
    val androidVersion: String,
    val osVersion: String,
    val fingerprint: String,
    val selinuxStatus: String,
    val seccompStatus: Int
)

/**
 * Message for the LKM update card: names both build numbers when they are known, and falls back
 * to the generic hint instead of guessing when the bundled build number is unavailable.
 */
@Composable
fun lkmUpdateMessage(state: HomeUiState): String {
    val running = state.ksuVersion
    val bundled = state.bundledLkmVersionCode
    return when {
        running != null && bundled != null && bundled > running ->
            stringResource(R.string.home_lkm_update_newer, running, bundled)
        running != null && bundled != null ->
            stringResource(R.string.home_lkm_version_mismatch, running, bundled)
        else -> stringResource(R.string.home_lkm_update_available)
    }
}

fun androidVersionLabel(
    release: String = Build.VERSION.RELEASE.orEmpty(),
    sdkInt: Int = Build.VERSION.SDK_INT,
): String = if (release.isBlank()) "API $sdkInt" else "$release (API $sdkInt)"

fun osVersionLabel(
    property: (String) -> String = ::getSystemProperty,
): String = property("ro.mi.os.version.incremental")
    .ifBlank { property("ro.build.version.incremental") }
    .ifBlank { Build.VERSION.INCREMENTAL.orEmpty() }

fun getManagerVersion(context: Context): ManagerVersion {
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)!!
    val versionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
    return ManagerVersion(
        versionName = packageInfo.versionName!!,
        versionCode = versionCode
    )
}
