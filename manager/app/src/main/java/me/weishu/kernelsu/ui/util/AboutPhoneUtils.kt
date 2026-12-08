package me.weishu.kernelsu.ui.util

import android.os.Build
import java.util.regex.Pattern

/**
 * Device and system version strings for the home info card.
 *
 * Ported from XMillet `ui/util/AboutPhoneUtils.kt` (univers629/XMillet, commit 755ceeeb). Only the
 * package name, the property-reader seam used by unit tests and the empty-string guard in
 * [compareValidVersion] differ; the XMS package-suffix comparison, the Beta suffix position, the
 * `OS` prefix and the fallback order follow upstream.
 */
object AboutPhoneUtils {
    private val VERSION_PATTERN = Pattern.compile("^[a-zA-Z][0-9]{1,3}$")

    fun getProp(name: String, def: String = ""): String = runCatching {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod("get", String::class.java, String::class.java)
        method.invoke(null, name, def) as? String ?: def
    }.getOrDefault(def)

    fun getAndroidVersion(
        release: String = getProp("ro.build.version.release"),
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): String = "${release.ifEmpty { Build.VERSION.RELEASE.orEmpty() }} (API $sdkInt)"

    fun getOsVersion(read: (String, String) -> String = ::getProp): String {
        var os = addVersionSuffix(read)
        if (os.isEmpty()) {
            os = read("ro.mi.os.version.incremental", "")
        }
        if (os.isEmpty()) {
            os = read("ro.system.build.version.incremental", "")
        }
        if (os.isEmpty()) {
            os = read("ro.build.version.incremental", Build.VERSION.INCREMENTAL.orEmpty())
        }
        val rawIncremental = read("ro.mi.os.version.incremental", "")
        return if (rawIncremental.startsWith("OS") && !os.startsWith("OS")) "OS$os" else os
    }

    private fun getOsVersionCode(read: (String, String) -> String): String {
        val str = read("ro.mi.os.version.incremental", "")
        return if (str.isEmpty() || !str.startsWith("OS") || str.length <= 2) str else str.substring(2)
    }

    private fun addVersionSuffix(read: (String, String) -> String): String {
        var xmsVersion = read("persist.sys.xms.version", "")
        val roXmsVersion = read("ro.mi.xms.version.incremental", "")
        val osVersionCode = getOsVersionCode(read)

        val isXmsValid = isValid(xmsVersion)
        val isRoXmsValid = isValid(roXmsVersion)
        if (!isXmsValid && !isRoXmsValid) {
            return osVersionCode
        }
        xmsVersion = if (isXmsValid) compareValidVersion(xmsVersion, roXmsVersion) else roXmsVersion
        return insertSuffixBeforeBeta(osVersionCode, xmsVersion)
    }

    private fun isValid(str: String): Boolean = str.isNotEmpty() && VERSION_PATTERN.matcher(str).matches()

    private fun compareValidVersion(s: String, s2: String): String {
        if (s2.isEmpty()) return s
        val c1 = s[0].lowercaseChar()
        val c2 = s2[0].lowercaseChar()
        if (c1 != c2) return if (c1 > c2) s else s2
        return try {
            val int1 = s.substring(1).toInt()
            val int2 = s2.substring(1).toInt()
            if (int1 >= int2) s else s2
        } catch (_: Exception) {
            s2
        }
    }

    private fun insertSuffixBeforeBeta(str: String, suffix: String): String {
        return when {
            str.endsWith("Beta") -> str.substring(0, str.length - 4).trim() + "." + suffix + " Beta"
            else -> "$str.$suffix"
        }
    }
}
