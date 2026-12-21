package com.shibo.applibrary.model

import android.icu.text.Transliterator
import java.util.Locale

object PinyinHelper {
    private val hanToLatin: Transliterator? by lazy {
        runCatching { Transliterator.getInstance("Han-Latin; NFD; [:Nonspacing Mark:] Remove; NFC") }.getOrNull()
    }

    data class SortKeys(
        val sectionLetter: Char,
        val sortKey: String,
        val pinyinFull: String,
        val pinyinInitials: String
    )

    fun buildSortKeys(label: String): SortKeys {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) {
            return SortKeys('#', "zzz", "", "")
        }
        val transliterated = runCatching {
            hanToLatin?.transliterate(trimmed) ?: trimmed
        }.getOrDefault(trimmed)

        val cleanedWords = transliterated
            .lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotEmpty() }

        val full = cleanedWords.joinToString("")
        val initials = cleanedWords.mapNotNull { it.firstOrNull() }.joinToString("")
        val firstChar = full.firstOrNull()?.uppercaseChar() ?: '#'
        val section = if (firstChar in 'A'..'Z') firstChar else '#'
        val sortKey = if (section == '#') "zzz_$full" else full

        return SortKeys(
            sectionLetter = section,
            sortKey = sortKey,
            pinyinFull = full,
            pinyinInitials = initials
        )
    }
}
