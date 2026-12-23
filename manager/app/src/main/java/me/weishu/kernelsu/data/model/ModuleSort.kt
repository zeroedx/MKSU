package me.weishu.kernelsu.data.model

import java.text.Collator

// KernelSU-Next 637c18b: selecting the active mode again restores ID order.
enum class ModuleSort {
    NAME_ASC, NAME_DESC, SIZE_ASC, SIZE_DESC, ENABLED, ACTION, WEB_UI, ID;

    val bySize get() = this == SIZE_ASC || this == SIZE_DESC

    fun toggle(choice: ModuleSort) = if (choice == this) ID else choice

    fun comparator(sizes: Map<String, Long>): Comparator<Module> {
        val primary: Comparator<Module> = when (this) {
            NAME_ASC -> compareBy { it.name.lowercase() }
            NAME_DESC -> compareByDescending { it.name.lowercase() }
            SIZE_ASC -> compareBy { sizes[it.id] ?: 0L }
            SIZE_DESC -> compareByDescending { sizes[it.id] ?: 0L }
            ENABLED -> compareByDescending { it.enabled }
            ACTION -> compareByDescending { it.hasActionScript }
            WEB_UI -> compareByDescending { it.hasWebUi }
            ID -> compareBy { it.id }
        }
        return primary.thenBy(Collator.getInstance(), Module::id)
    }

    companion object {
        fun fromStored(value: String?, enabledFirst: Boolean, actionFirst: Boolean): ModuleSort =
            entries.firstOrNull { it.name == value } ?: when {
                enabledFirst -> ENABLED
                actionFirst -> ACTION
                else -> NAME_ASC
            }
    }
}
