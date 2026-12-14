package com.example

import com.example.model.NovaData
import com.example.model.NovaSettings
import com.example.model.ReleaseItemType
import com.example.model.ReleaseNotes
import com.example.overlay.GitHubUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LumaReleaseAuditTest {

    @Test
    fun releaseIdentity_matchesLuma100() {
        assertEquals("com.narvo.luma", BuildConfig.APPLICATION_ID)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
        assertEquals(1, BuildConfig.VERSION_CODE)
    }

    @Test
    fun semVerComparison_handlesMultiDigitAndInvalidTags() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.10.0", "1.9.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("v1.0.1", "1.0.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.0.0", "1.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("v1.0.0", "1.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("0.9.9", "1.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.0.0-beta1", "1.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("release-abc", "1.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("", "1.0.0"))
    }

    @Test
    fun releaseNotes_contains100AndValidDestinations() {
        val v1 = ReleaseNotes.entryForVersionCode(1)
        assertNotNull("Expected ReleaseEntry for versionCode=1", v1)
        assertEquals("1.0.0", v1!!.versionName)
        assertTrue(v1.items.isNotEmpty())
        assertTrue(v1.items.all { it.type == ReleaseItemType.NEW })
        v1.items.forEach { item ->
            assertNotNull("Expected destination for ${item.title}", item.destination)
            assertNotNull("Expected anchorKey for ${item.title}", item.anchorKey)
        }

        val sample = ReleaseNotes.DEBUG_SAMPLE
        assertTrue(sample.isSamplePreview)
        assertEquals(
            setOf(ReleaseItemType.NEW, ReleaseItemType.IMPROVED, ReleaseItemType.FIXED, ReleaseItemType.REMOVED),
            sample.items.map { it.type }.toSet()
        )
        sample.items.filter { it.type == ReleaseItemType.REMOVED }.forEach { removed ->
            assertNull("Removed items must not be tappable", removed.destination)
        }
    }

    @Test
    fun novaSettings_defaultsMatchFirstRunRequirements() {
        val defaults = NovaSettings()
        assertFalse("Story screen must default to unseen on fresh install", defaults.storySeen)
        assertEquals(-1, defaults.lastSeenVersionCode)
    }

    @Test
    fun novaData_hasZeroForbiddenBrandingInUserCopy() {
        val forbidden = listOf("dynamic island", "island", "nova")
        val allStrings = buildList {
            NovaData.ACTIVITY_ITEMS.forEach { add(it.title); add(it.subtitle) }
            NovaData.DEMOS.forEach { add(it.title); add(it.subtitle) }
            NovaData.PERMS.forEach { add(it.name); add(it.why); add(it.reads); add(it.never) }
            NovaData.INFO.values.forEach { add(it.title); addAll(it.bullets) }
        }
        allStrings.forEach { text ->
            val lower = text.lowercase()
            forbidden.forEach { term ->
                assertFalse("Forbidden term '$term' found in user copy: $text", lower.contains(term))
            }
        }
    }
}
