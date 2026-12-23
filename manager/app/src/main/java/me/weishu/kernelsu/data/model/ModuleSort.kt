package me.weishu.kernelsu.data.model

enum class ModuleSort {
    ENABLED, ACTION, WEB_UI;

    fun toggle(current: Set<ModuleSort>): Set<ModuleSort> =
        if (this in current) current - this else current + this

    companion object {
        fun comparator(priorities: Set<ModuleSort>): Comparator<Module> {
            // Priorities only reorder modules within the same initial.
            return compareBy<Module> { it.name.firstOrNull()?.lowercaseChar() }
                .thenByDescending { WEB_UI in priorities && it.hasWebUi }
                .thenByDescending { ACTION in priorities && it.hasActionScript }
                .thenByDescending { ENABLED in priorities && it.enabled }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
        }

        fun fromStored(
            saved: Set<String>?,
            legacyMode: String?,
            enabledFirst: Boolean,
            actionFirst: Boolean,
        ): Set<ModuleSort> {
            if (saved != null) return entries.filterTo(mutableSetOf()) { it.name in saved }
            if (legacyMode != null) return setOfNotNull(entries.find { it.name == legacyMode })
            return buildSet {
                if (enabledFirst) add(ENABLED)
                if (actionFirst) add(ACTION)
            }
        }
    }
}
