package com.justwen.androidnga.ui.compose.miuix

/** Presentation only: the model and accessibility retain the real, uncapped count. */
fun miuixActionBadgeLabel(count: Int): String? = when {
    count <= 0 -> null
    count <= 99 -> count.toString()
    else -> "99+"
}

fun miuixActionBadgeDescription(title: String, count: Int): String =
    if (count > 0) "$title，${count}条未读" else title
