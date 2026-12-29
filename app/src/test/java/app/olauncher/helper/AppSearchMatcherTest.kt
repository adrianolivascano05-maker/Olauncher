package app.olauncher.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSearchMatcherTest {
    @Test
    fun `exact case-insensitive substring matches`() {
        assertTrue(appLabelMatches("Camera", "cam"))
        assertTrue(appLabelMatches("Camera", "CAMERA"))
    }

    @Test
    fun `no match when query is not a substring at all`() {
        assertFalse(appLabelMatches("Camera", "xyz"))
    }

    @Test
    fun `query is trimmed before the plain substring check`() {
        assertTrue(appLabelMatches("Camera", "  cam  "))
    }

    @Test
    fun `diacritics are ignored — cafe matches Café`() {
        assertTrue(appLabelMatches("Café", "cafe"))
    }

    @Test
    fun `diacritics in the query are also normalised`() {
        assertTrue(appLabelMatches("Cafe", "café"))
    }

    @Test
    fun `separator characters are ignored on both sides`() {
        assertTrue(appLabelMatches("Google Maps", "googlemaps"))
        assertTrue(appLabelMatches("Google-Maps", "google maps"))
        assertTrue(appLabelMatches("Sam's App", "sams app"))
    }

    @Test
    fun `blank query matches everything, via plain substring semantics`() {
        // String.contains("") is always true — this mirrors the pre-existing behaviour
        // exactly (not a new edge case introduced by extracting this function). The
        // production caller (AppDrawerAdapter) never reaches this path with a blank
        // query: it shows the unfiltered list instead via its own isNullOrBlank() guard.
        assertTrue(appLabelMatches("Camera", ""))
        assertTrue(appLabelMatches("Camera", "   "))
    }

    @Test
    fun `normalized match still requires real content, not just separators`() {
        // A query of only separator characters normalizes to an empty string,
        // which must not vacuously match every label via the fallback path.
        assertFalse(appLabelMatches("Camera", "---"))
    }
}

class SearchKeyTest {
    private fun score(label: String, query: String, realName: String? = null) =
        SearchKey(label, realName).score(SearchQuery(query))

    @Test
    fun `a name that starts with the query beats one that only contains it`() {
        // "ma" used to open Cámara, the first in A to Z
        assertTrue(score("Maps", "ma") > score("Cámara", "ma"))
        assertTrue(score("Maps", "ma") > score("Gmail", "ma"))
    }

    @Test
    fun `a later word that starts with the query beats a match in the middle`() {
        assertTrue(score("Google Maps", "ma") > score("Cámara", "ma"))
        assertTrue(score("Maps", "ma") > score("Google Maps", "ma"))
    }

    @Test
    fun `initials find an app of several words`() {
        assertTrue(score("Google Maps", "gm") > 0)
        assertTrue(score("Google Maps", "gm") > score("Enigma", "gm"))
        assertEquals(0, score("Gmail", "gx"))
    }

    @Test
    fun `accents and separators do not matter`() {
        assertEquals(score("Camara", "cam"), score("Cámara", "cam"))
        assertTrue(score("Google Maps", "googlemaps") > 0)
        assertTrue(score("Sam's App", "sams app") > 0)
        assertTrue(score("Café", "CAFÉ") > 0)
    }

    @Test
    fun `everything the plain match finds has a score, and nothing else`() {
        val labels = listOf("Camera", "Café", "Google Maps", "Google-Maps", "Sam's App", "Gmail", "C++ Tutor", "Reloj")
        val queries = listOf("cam", "CAMERA", "  cam  ", "cafe", "café", "googlemaps", "google maps", "sams app", "xyz", "c++", "oj", "ma")
        for (label in labels) for (query in queries) {
            assertEquals("$label / $query", appLabelMatches(label, query), score(label, query) > 0)
        }
    }

    @Test
    fun `a renamed app is found by its real name, under the same match on a shown name`() {
        assertEquals(0, score("Chat", "whats"))
        assertTrue(score("Chat", "whats", realName = "WhatsApp") > 0)
        assertTrue(score("WhatsApp", "whats") > score("Chat", "whats", realName = "WhatsApp"))
        // A start on the real name still beats a match in the middle of a shown one
        assertTrue(score("Chat", "whats", realName = "WhatsApp") > score("Sowhatsit", "whats"))
    }

    @Test
    fun `the name shown counts when it is the better match`() {
        assertEquals(score("Chat", "ch"), score("Chat", "ch", realName = "WhatsApp"))
    }

    @Test
    fun `a blank query matches nothing`() {
        assertEquals(0, score("Camera", ""))
        assertEquals(0, score("Camera", "   "))
    }
}
