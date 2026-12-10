package me.weishu.kernelsu.ui.util

import org.junit.Assert.assertEquals
import org.junit.Test

class AboutPhoneUtilsTest {

    private fun props(vararg pairs: Pair<String, String>): (String, String) -> String {
        val map = pairs.toMap()
        return { name, def -> map[name] ?: def }
    }

    @Test
    fun androidVersionCombinesReleaseAndApiLevel() {
        assertEquals("17 (API 37)", AboutPhoneUtils.getAndroidVersion(release = "17", sdkInt = 37))
    }

    @Test
    fun osVersionAppendsXmsSuffixWithoutOsPrefix() {
        val read = props(
            "ro.mi.os.version.incremental" to "OS4.0.6.0.XPCCNXM",
            "persist.sys.xms.version" to "X3",
        )
        assertEquals("4.0.6.0.XPCCNXM.X3", AboutPhoneUtils.getOsVersion(read))
    }

    @Test
    fun osVersionKeepsHigherXmsSuffix() {
        val read = props(
            "ro.mi.os.version.incremental" to "OS4.0.6.0.XPCCNXM",
            "persist.sys.xms.version" to "X3",
            "ro.mi.xms.version.incremental" to "X5",
        )
        assertEquals("4.0.6.0.XPCCNXM.X5", AboutPhoneUtils.getOsVersion(read))
    }

    @Test
    fun osVersionPutsSuffixBeforeBeta() {
        val read = props(
            "ro.mi.os.version.incremental" to "OS3.0.313.0 Beta",
            "persist.sys.xms.version" to "X7",
        )
        assertEquals("3.0.313.0.X7 Beta", AboutPhoneUtils.getOsVersion(read))
    }

    @Test
    fun osVersionWithoutXmsOmitsOsPrefix() {
        val read = props("ro.mi.os.version.incremental" to "OS4.0.6.0.XPCCNXM")
        assertEquals("4.0.6.0.XPCCNXM", AboutPhoneUtils.getOsVersion(read))
    }

    @Test
    fun osVersionFallsBackToSystemIncremental() {
        val read = props("ro.system.build.version.incremental" to "SYS1.2.3")
        assertEquals("SYS1.2.3", AboutPhoneUtils.getOsVersion(read))
    }

    @Test
    fun osVersionOmitsOsPrefixFromFallback() {
        val read = props("ro.system.build.version.incremental" to "OS4.0.6.0.XPCCNXM")
        assertEquals("4.0.6.0.XPCCNXM", AboutPhoneUtils.getOsVersion(read))
    }

    @Test
    fun osVersionFallsBackToBuildIncremental() {
        val read = props("ro.build.version.incremental" to "V417IR.1.2.3")
        assertEquals("V417IR.1.2.3", AboutPhoneUtils.getOsVersion(read))
    }
}
