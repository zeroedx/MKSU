plugins {
    alias(libs.plugins.agp.app) apply false
    alias(libs.plugins.kotlin) apply false
    alias(libs.plugins.compose.compiler) apply false
}

extra["androidMinSdkVersion"] = 31
extra["androidTargetSdkVersion"] = 37
extra["androidCompileSdkVersion"] = 37
extra["androidCompileSdkVersionMinor"] = 2
extra["androidBuildToolsVersion"] = "37.0.0"
extra["androidCompileNdkVersion"] = libs.versions.ndk.get()
extra["androidSourceCompatibility"] = JavaVersion.VERSION_21
extra["androidTargetCompatibility"] = JavaVersion.VERSION_21
extra["managerVersionCode"] = getVersionCode()
extra["managerVersionName"] = getVersionName()

fun getGitCommitCount(): Int {
    val process = Runtime.getRuntime().exec(arrayOf("git", "rev-list", "--count", "HEAD"))
    return process.inputStream.bufferedReader().use { it.readText().trim().toInt() }
}

fun getVersionCode(): Int {
    // Shared by the kernel and ksud as well: 40000 + commit count.
    val commitCount = getGitCommitCount()
    return 40000 + commitCount
}

fun getVersionName(): String {
    // The commit count drives the minor digit: 428xx -> 4.2.8, 429xx -> 4.2.9, 430xx -> 4.3.0.
    val versionCode = getVersionCode()
    return "${versionCode / 10000}.${versionCode / 1000 % 10}.${versionCode / 100 % 10}"
}
