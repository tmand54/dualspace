package io.github.tmand54.dualspace

import io.github.tmand54.dualspace.space.AppSearch
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppSearchTest {
    private data class App(val label: String, val pkg: String)

    private val apps = listOf(
        App("WhatsApp", "com.whatsapp"),
        App("Messenger", "com.facebook.orca"),
        App("Facebook", "com.facebook.katana"),
        App("Telegram", "org.telegram.messenger"),
        App("Écran", "com.example.ecran"),
    )

    private fun search(query: String) = AppSearch.filter(apps, query, { it.label }, { it.pkg }).map { it.label }

    @Test
    fun blankQueryKeepsEverything() {
        assertEquals(apps.map { it.label }, search("   "))
    }

    @Test
    fun matchesLabelCaseInsensitively() {
        assertEquals(listOf("WhatsApp"), search("whats"))
    }

    @Test
    fun matchesPackageNameAndRanksLabelPrefixFirst() {
        // "messenger" is Messenger's label and part of Telegram's package name.
        assertEquals(listOf("Messenger", "Telegram"), search("messenger"))
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(listOf("Messenger"), search("facebook orca"))
        assertEquals(emptyList<String>(), search("facebook telegram"))
    }

    @Test
    fun labelOrderIgnoresCaseAndAccents() {
        val sorted = listOf("telegram", "Écran", "facebook", "WhatsApp", "ebay")
            .sortedWith(AppSearch.labelOrder<String>(Locale.ENGLISH) { it })
        assertEquals(listOf("ebay", "Écran", "facebook", "telegram", "WhatsApp"), sorted)
    }
}
