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
    private val alpha = a.copy(name = "alpha", enabled = true)
    private val atlas = a.copy(id = "b", name = "Atlas", enabled = true, hasWebUi = true)
    private val beta = atlas.copy(id = "c", name = "Beta", hasActionScript = true)
    private val all = ModuleSort.entries.toSet()

    @Test
    fun namesAreAscendingByDefaultAndIdBreaksTies() {
        val input = listOf(beta, atlas, alpha.copy(id = "d"), alpha)
        assertEquals(listOf("a", "d", "b", "c"), input.sortedWith(ModuleSort.comparator(emptySet())).map { it.id })
    }

    @Test
    fun prioritiesApplyAcrossInitials() {
        val result = listOf(beta, alpha, atlas).sortedWith(ModuleSort.comparator(all))
        assertEquals(listOf(beta, atlas, alpha), result)
    }

    @Test
    fun webUiOutranksActionAndNamesOrderEachGroup() {
        val web = atlas.copy(id = "d", name = "Zulu")
        val action = alpha.copy(id = "e", name = "Able", hasActionScript = true)
        val input = listOf(alpha, action, web, beta, atlas)
        val sort = ModuleSort.comparator(setOf(ModuleSort.ACTION, ModuleSort.WEB_UI))
        assertEquals(listOf(beta, atlas, web, action, alpha), input.sortedWith(sort))
    }

    @Test
    fun webUiThenActionThenNameThenEnabled() {
        val both = atlas.copy(id = "d", hasActionScript = true, enabled = false)
        val action = alpha.copy(id = "e", hasActionScript = true, enabled = false)
        val disabled = alpha.copy(id = "f", name = "Aardvark", enabled = false)
        val input = listOf(disabled, alpha, atlas, action, both)
        assertEquals(listOf(both, atlas, action, disabled, alpha), input.sortedWith(ModuleSort.comparator(all)))
        assertEquals(action, listOf(atlas, action).sortedWith(ModuleSort.comparator(setOf(ModuleSort.ACTION))).first())
    }

    @Test
    fun enabledBreaksOnlyMatchingNamesBeforeId() {
        val disabled = alpha.copy(id = "a", enabled = false)
        val enabled = alpha.copy(id = "z", name = "Alpha")
        val earlier = disabled.copy(id = "b", name = "Aardvark")
        val input = listOf(disabled, enabled, earlier)
        assertEquals(listOf(earlier, enabled, disabled), input.sortedWith(ModuleSort.comparator(all)))
        val withoutEnabled = ModuleSort.comparator(all - ModuleSort.ENABLED)
        assertEquals(listOf(earlier, disabled, enabled), input.sortedWith(withoutEnabled))
    }

    @Test
    fun eachTogglePreservesOtherChoicesAndPersists() {
        for (mask in 0..7) {
            val choices = ModuleSort.entries.filterIndexed { index, _ -> mask and (1 shl index) != 0 }.toSet()
            assertEquals(choices, ModuleSort.fromStored(choices.map { it.name }.toSet(), "ENABLED", true, true))
            for (option in all) {
                val changed = option.toggle(choices)
                assertEquals(option !in choices, option in changed)
                assertEquals(choices - option, changed - option)
            }
        }
    }

    @Test
    fun legacyPreferencesMigrate() {
        assertEquals(emptySet<ModuleSort>(), ModuleSort.fromStored(null, "SIZE_DESC", false, false))
        assertEquals(setOf(ModuleSort.WEB_UI), ModuleSort.fromStored(null, "WEB_UI", false, false))
        assertEquals(setOf(ModuleSort.ENABLED, ModuleSort.ACTION), ModuleSort.fromStored(null, null, true, true))
    }
}
