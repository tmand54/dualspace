package io.github.tmand54.dualspace.space

import java.text.Collator
import java.util.Locale

/** Plain-Kotlin helpers for ordering and searching app lists (kept free of Android types for tests). */
object AppSearch {

    /** Alphabetical by label, ignoring case and accents, the way launchers sort apps. */
    fun <T> labelOrder(locale: Locale = Locale.getDefault(), label: (T) -> String): Comparator<T> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }
        return Comparator { a, b -> collator.compare(label(a), label(b)) }
    }

    /**
     * Items whose label or package contains every word of [query]. Matches at the start of the
     * label come first; otherwise the input order is kept.
     */
    fun <T> filter(items: List<T>, query: String, label: (T) -> String, packageName: (T) -> String): List<T> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return items
        return items
            .filter { item ->
                val haystack = "${label(item)} ${packageName(item)}".lowercase()
                words.all { it in haystack }
            }
            .sortedBy { if (label(it).lowercase().startsWith(words.first())) 0 else 1 }
    }
}
