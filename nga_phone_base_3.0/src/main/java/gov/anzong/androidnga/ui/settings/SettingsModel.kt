package gov.anzong.androidnga.ui.settings

/**
 * Pure Kotlin / Compose settings schema shared by both the Classic Material 3 and Miuix
 * settings surfaces, replacing AndroidX Preference hierarchies and XML preference files.
 */
data class SettingsSection(
    val title: String?,
    val items: List<SettingsItem>,
)

sealed class SettingsItem {
    abstract val key: String
    abstract val title: String
    abstract val summary: String?
    abstract val enabled: Boolean

    data class Switch(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val checked: Boolean,
        override val enabled: Boolean = true,
        val onCheckedChange: (Boolean) -> Unit,
    ) : SettingsItem()

    data class Choice(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val dialogTitle: String = title,
        val entries: List<String>,
        val values: List<String>,
        val selectedValue: String,
        override val enabled: Boolean = true,
        val useCustomDialog: Boolean = false,
        val onValueSelected: (String) -> Unit = {},
        val onClick: (() -> Unit)? = null,
    ) : SettingsItem() {
        val selectedIndex: Int
            get() = values.indexOf(selectedValue).coerceAtLeast(0)

        val selectedEntry: String?
            get() = values.indexOf(selectedValue)
                .takeIf { it in entries.indices }
                ?.let { entries[it] }
    }

    data class TextInput(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val dialogTitle: String = title,
        val dialogMessage: String? = null,
        val currentValue: String = "",
        override val enabled: Boolean = true,
        val useCustomDialog: Boolean = false,
        val onValueCommitted: (String) -> Unit = {},
        val onClick: (() -> Unit)? = null,
    ) : SettingsItem()

    data class Action(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val showChevron: Boolean = false,
        override val enabled: Boolean = true,
        val onClick: () -> Unit,
    ) : SettingsItem()
}
