package me.weishu.kernelsu.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModuleSortTest {
    private val a = Module(
        id = "a", name = "Zulu", author = "", version = "", versionCode = 1,
        description = "", enabled = false, update = false, remove = false,
        updateJson = "", hasWebUi = false, hasActionScript = false,
        metamodule = false, actionIconPath = null, webUiIconPath = null,
    )
    private val b = a.copy(id = "b", name = "alpha", hasActionScript = true)
    private val c = a.copy(id = "c", name = "Beta", enabled = true, hasWebUi = true)
    private val modules = listOf(c, b, a)

    private fun order(sort: ModuleSort) = modules.sortedWith(
        sort.comparator(mapOf("a" to 5_000_000_000L, "b" to 30L, "c" to 30L))
    ).joinToString("") { it.id }

    @Test
    fun namesIgnoreCaseAndSizesUseLongWithIdTieBreak() {
        assertEquals("bca", order(ModuleSort.NAME_ASC))
        assertEquals("acb", order(ModuleSort.NAME_DESC))
        assertEquals("bca", order(ModuleSort.SIZE_ASC))
        assertEquals("abc", order(ModuleSort.SIZE_DESC))
        assertEquals("abc", order(ModuleSort.ID))
    }

    @Test
    fun prioritiesAreIndependent() {
        assertEquals("bac", order(ModuleSort.ACTION))
        assertEquals("cab", order(ModuleSort.WEB_UI))
        assertEquals("cab", order(ModuleSort.ENABLED))
        val webOnly = c.copy(enabled = false)
        val enabledOnly = b.copy(enabled = true)
        val pair = listOf(webOnly, enabledOnly)
        assertEquals(webOnly, pair.sortedWith(ModuleSort.WEB_UI.comparator(emptyMap())).first())
        assertEquals(enabledOnly, pair.sortedWith(ModuleSort.ENABLED.comparator(emptyMap())).first())
    }

    @Test
    fun switchingAndRestoringPreferences() {
        assertEquals(ModuleSort.NAME_ASC, ModuleSort.fromStored(null, false, false))
        assertEquals(ModuleSort.ENABLED, ModuleSort.fromStored(null, true, true))
        assertEquals(ModuleSort.ACTION, ModuleSort.fromStored(null, false, true))
        assertEquals(ModuleSort.SIZE_ASC, ModuleSort.ACTION.toggle(ModuleSort.SIZE_ASC))
        for (sort in ModuleSort.entries) {
            assertEquals(ModuleSort.ID, sort.toggle(sort))
            assertEquals(sort, ModuleSort.fromStored(sort.name, true, true))
        }
    }
}
