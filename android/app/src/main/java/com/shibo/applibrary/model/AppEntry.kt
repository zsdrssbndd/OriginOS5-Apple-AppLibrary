package com.shibo.applibrary.model

import android.content.ComponentName
import android.graphics.drawable.Drawable

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: Drawable,
    val firstInstallTime: Long,
    val isSystemApp: Boolean,
    val androidCategory: Int,
    val sectionLetter: Char,
    val sortKey: String,
    val pinyinFull: String,
    val pinyinInitials: String,
    val usageScore: Long = 0L
) {
    val componentName: ComponentName
        get() = ComponentName(packageName, activityName)

    fun matchesQuery(rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return true
        return label.lowercase().contains(q) ||
            pinyinFull.contains(q) ||
            pinyinInitials.contains(q) ||
            packageName.lowercase().contains(q)
    }
}

data class AppCategoryPod(
    val id: String,
    val title: String,
    val apps: List<AppEntry>,
    val isPinned: Boolean = false
)
