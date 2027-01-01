package gov.anzong.androidnga.ui.settings

data class DarkModePrefs(
    val followSystem: Boolean,
    val nightMode: Boolean,
)

object DarkModeOption {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    val entries: List<String> = listOf("跟随系统", "浅色", "深色")
    val values: List<String> = listOf(SYSTEM, LIGHT, DARK)

    fun fromPreferences(followSystem: Boolean, nightMode: Boolean): String = when {
        followSystem -> SYSTEM
        nightMode -> DARK
        else -> LIGHT
    }

    fun toPreferences(option: String): DarkModePrefs = when (option) {
        LIGHT -> DarkModePrefs(followSystem = false, nightMode = false)
        DARK -> DarkModePrefs(followSystem = false, nightMode = true)
        else -> DarkModePrefs(followSystem = true, nightMode = false)
    }

    fun afterFollowSystemChange(enabled: Boolean, currentOption: String, effectiveOption: String): String {
        if (enabled) return SYSTEM
        if (currentOption == LIGHT || currentOption == DARK) return currentOption
        return effectiveOption.takeIf { it == LIGHT || it == DARK } ?: LIGHT
    }

    fun labelFor(option: String): String = when (option) {
        LIGHT -> "浅色"
        DARK -> "深色"
        else -> "跟随系统"
    }
}

fun buildHubSections(
    categories: List<SettingsCategory>,
    onOpenCategory: (String) -> Unit,
): List<SettingsSection> = categories
    .groupBy { it.groupIndex }
    .toSortedMap()
    .values
    .map { group ->
        SettingsSection(
            title = null,
            items = group.map { category ->
                SettingsItem.Action(
                    key = category.id,
                    title = category.title,
                    summary = category.summary,
                    showChevron = true,
                    icon = category.icon,
                    keywords = category.keywords,
                    onClick = {
                        val directAction = category.onOpen
                        if (directAction != null) {
                            directAction()
                        } else {
                            onOpenCategory(category.id)
                        }
                    },
                )
            },
        )
    }

/** Keep search metadata, not the actions captured when the category tree was built. */
internal fun buildSettingsSearchIndex(
    categories: List<SettingsCategory>,
    resolve: (String) -> SettingsItem?,
): List<SettingsCategory> {
    fun click(key: String): () -> Unit = {
        when (val item = resolve(key)) {
            is SettingsItem.Action -> item.onClick()
            is SettingsItem.Choice -> item.onClick?.invoke()
            is SettingsItem.TextInput -> item.onClick?.invoke()
            else -> Unit
        }
    }

    fun bind(item: SettingsItem): SettingsItem {
        val key = item.key
        return when (item) {
            is SettingsItem.Action -> item.copy(onClick = click(key))
            is SettingsItem.Switch -> item.copy(onCheckedChange = { checked ->
                (resolve(key) as? SettingsItem.Switch)?.onCheckedChange?.invoke(checked)
            })
            is SettingsItem.Choice -> item.copy(
                onClick = item.onClick?.let { click(key) },
                onValueSelected = { value -> (resolve(key) as? SettingsItem.Choice)?.onValueSelected?.invoke(value) },
                inlineDarkMode = item.inlineDarkMode?.copy(onFollowSystemChange = { follow ->
                    (resolve(key) as? SettingsItem.Choice)?.inlineDarkMode?.onFollowSystemChange?.invoke(follow)
                }),
            )
            is SettingsItem.TextInput -> item.copy(
                onClick = item.onClick?.let { click(key) },
                onValueCommitted = { value -> (resolve(key) as? SettingsItem.TextInput)?.onValueCommitted?.invoke(value) },
            )
        }
    }

    return categories.map { category ->
        category.copy(
            onOpen = category.onOpen?.let { click(category.id) },
            sections = category.sections.map { it.copy(items = it.items.map(::bind)) },
        )
    }
}

fun searchSettingsCategories(
    categories: List<SettingsCategory>,
    rawQuery: String,
): List<SettingsSection> {
    val query = rawQuery.trim()
    if (query.isEmpty()) return emptyList()

    return categories.mapNotNull { category ->
        val categoryMatches = matchesQuery(category.title, query) ||
            category.keywords.any { matchesQuery(it, query) }

        if (category.onOpen != null && category.sections.isEmpty()) {
            val directMatches = categoryMatches || matchesQuery(category.summary, query)
            if (!directMatches) return@mapNotNull null
            SettingsSection(
                title = category.title,
                items = listOf(
                    SettingsItem.Action(
                        key = category.id,
                        title = category.title,
                        summary = category.summary,
                        showChevron = true,
                        icon = category.icon,
                        keywords = category.keywords,
                        categoryLabel = category.title,
                        onClick = category.onOpen,
                    ),
                ),
            )
        } else {
            val matchedItems = buildList {
                category.sections.forEach { section ->
                    val directItems = section.items.filter { itemMatchesQuery(it, query) }
                    when {
                        directItems.isNotEmpty() -> {
                            directItems.forEach { add(it.withCategoryLabel(category.title)) }
                        }

                        matchesQuery(section.title, query) -> {
                            section.items.forEach { add(it.withCategoryLabel(category.title)) }
                        }
                    }
                }
            }.ifEmpty {
                if (categoryMatches) {
                    category.sections.flatMap { section ->
                        section.items.map { it.withCategoryLabel(category.title) }
                    }
                } else {
                    emptyList()
                }
            }
            if (matchedItems.isEmpty()) {
                null
            } else {
                SettingsSection(title = category.title, items = matchedItems)
            }
        }
    }
}

fun findSettingInCategories(
    categories: List<SettingsCategory>,
    key: String,
): SettingsItem? {
    categories.asSequence()
        .flatMap { it.sections.asSequence() }
        .flatMap { it.items.asSequence() }
        .firstOrNull { it.key == key }
        ?.let { return it }

    val directCategory = categories.firstOrNull { it.id == key } ?: return null
    val onOpen = directCategory.onOpen ?: return null
    return SettingsItem.Action(
        key = directCategory.id,
        title = directCategory.title,
        summary = directCategory.summary,
        showChevron = true,
        icon = directCategory.icon,
        keywords = directCategory.keywords,
        onClick = onOpen,
    )
}

private fun itemMatchesQuery(item: SettingsItem, query: String): Boolean {
    if (matchesQuery(item.title, query)) return true
    if (matchesQuery(item.summary, query)) return true
    if (item.keywords.any { matchesQuery(it, query) }) return true
    if (item is SettingsItem.Choice) {
        if (matchesQuery(item.selectedEntry, query)) return true
        if (item.entries.any { matchesQuery(it, query) }) return true
    }
    return false
}

private fun matchesQuery(text: String?, query: String): Boolean =
    !text.isNullOrEmpty() && text.contains(query, ignoreCase = true)
