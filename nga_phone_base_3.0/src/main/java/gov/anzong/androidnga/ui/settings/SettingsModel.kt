package gov.anzong.androidnga.ui.settings

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Pure Kotlin / Compose settings schema shared by both the Classic Material 3 and Miuix
 * settings surfaces, replacing AndroidX Preference hierarchies and XML preference files.
 */
data class SettingsSection(
    val title: String?,
    val items: List<SettingsItem>,
)

data class SettingsCategory(
    val id: String,
    val title: String,
    val summary: String? = null,
    val icon: ImageVector? = null,
    val groupIndex: Int = 0,
    val keywords: List<String> = emptyList(),
    val sections: List<SettingsSection> = emptyList(),
    val onOpen: (() -> Unit)? = null,
)

data class SettingsSearchBarState(
    val query: String,
    val placeholder: String = "搜索设置",
    val emptyMessage: String = "未找到匹配的设置项",
    val clearFocusTrigger: Int = 0,
    val onQueryChange: (String) -> Unit,
)

data class DarkModeControl(
    val followSystemTitle: String,
    val effectiveValue: String,
    val followSystem: Boolean,
    val onFollowSystemChange: (Boolean) -> Unit,
)

sealed class SettingsItem {
    abstract val key: String
    abstract val title: String
    abstract val summary: String?
    abstract val enabled: Boolean
    abstract val icon: ImageVector?
    abstract val keywords: List<String>
    abstract val categoryLabel: String?

    fun withCategoryLabel(label: String?): SettingsItem = when (this) {
        is Switch -> copy(categoryLabel = label)
        is Choice -> copy(categoryLabel = label)
        is TextInput -> copy(categoryLabel = label)
        is Action -> copy(categoryLabel = label)
    }

    data class Switch(
        override val key: String,
        override val title: String,
        override val summary: String? = null,
        val checked: Boolean,
        override val enabled: Boolean = true,
        override val icon: ImageVector? = null,
        override val keywords: List<String> = emptyList(),
        override val categoryLabel: String? = null,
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
        override val icon: ImageVector? = null,
        override val keywords: List<String> = emptyList(),
        override val categoryLabel: String? = null,
        val useCustomDialog: Boolean = false,
        val onValueSelected: (String) -> Unit = {},
        val onClick: (() -> Unit)? = null,
        val inlineDarkMode: DarkModeControl? = null,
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
        override val icon: ImageVector? = null,
        override val keywords: List<String> = emptyList(),
        override val categoryLabel: String? = null,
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
        override val icon: ImageVector? = null,
        override val keywords: List<String> = emptyList(),
        override val categoryLabel: String? = null,
        val onClick: () -> Unit,
    ) : SettingsItem()
}
