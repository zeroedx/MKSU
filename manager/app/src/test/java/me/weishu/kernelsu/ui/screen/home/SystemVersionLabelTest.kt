package me.weishu.kernelsu.ui.screen.home

import org.junit.Assert.assertEquals
import org.junit.Test

class SystemVersionLabelTest {

    @Test
    fun androidVersionCombinesReleaseAndApiLevel() {
        assertEquals("17 (API 37)", androidVersionLabel(release = "17", sdkInt = 37))
    }

    @Test
    fun androidVersionFallsBackToApiLevelOnly() {
        assertEquals("API 37", androidVersionLabel(release = "", sdkInt = 37))
        assertEquals("API 36", androidVersionLabel(release = "  ", sdkInt = 36))
    }

    @Test
    fun osVersionPrefersMiOsIncremental() {
        val props = mapOf(
            "ro.mi.os.version.incremental" to "OS4.0.6.0.XPCCNXM",
            "ro.build.version.incremental" to "V417IR.1.2.3",
        )
        assertEquals("OS4.0.6.0.XPCCNXM", osVersionLabel { props[it].orEmpty() })
    }

    @Test
    fun osVersionFallsBackToSystemIncremental() {
        val props = mapOf("ro.build.version.incremental" to "V417IR.1.2.3")
        assertEquals("V417IR.1.2.3", osVersionLabel { props[it].orEmpty() })
    }
}
