package com.music.bitchord.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Picking the update's APK and deciding whether a release is newer.
 *
 * Pinned because both went wrong in shipped builds: the release workflow names
 * its APKs "-arm64" and "-universal", neither of which the old picker read as
 * an ABI, so every phone was handed the arm64 build; and the overhaul reset
 * the display version from 4.4.0 to 0.1, which a name-only comparison reads as
 * a downgrade.
 */
class UpdateReleaseTest {

    private val release = listOf(
        "Nevera-v0.1-beta2-arm64.apk" to "url-arm64",
        "Nevera-v0.1-beta2-universal.apk" to "url-universal",
    )

    @Test
    fun `an arm64 phone gets the arm64 APK`() {
        assertEquals(
            "url-arm64",
            UpdateRelease.pickApk(release, "Nevera-", listOf("arm64-v8a", "armeabi-v7a", "armeabi")),
        )
    }

    @Test
    fun `a 32-bit phone gets the universal APK, never the arm64 one`() {
        assertEquals(
            "url-universal",
            UpdateRelease.pickApk(release, "Nevera-", listOf("armeabi-v7a", "armeabi")),
        )
    }

    @Test
    fun `asset order does not decide the pick`() {
        assertEquals(
            "url-universal",
            UpdateRelease.pickApk(release.reversed(), "Nevera-", listOf("x86_64")),
        )
        assertEquals(
            "url-arm64",
            UpdateRelease.pickApk(release.reversed(), "Nevera-", listOf("arm64-v8a")),
        )
    }

    @Test
    fun `gradle split names are read too`() {
        val assets = listOf(
            "Nevera-v1.0_armeabi-v7a.apk" to "url-v7a",
            "Nevera-v1.0.apk" to "url-plain",
        )
        assertEquals("url-v7a", UpdateRelease.pickApk(assets, "Nevera-", listOf("armeabi-v7a")))
        assertEquals("url-plain", UpdateRelease.pickApk(assets, "Nevera-", listOf("x86_64")))
    }

    @Test
    fun `other apps' APKs and other files are ignored`() {
        val assets = listOf(
            "NeveraTV-v1.0-universal.apk" to "url-tv",
            "Nevera-v1.0-universal.aab" to "url-bundle",
        )
        assertNull(UpdateRelease.pickApk(assets, "Nevera-", listOf("arm64-v8a")))
    }

    @Test
    fun `the version code marker is read and hidden from the notes`() {
        val notes = "## Nevera\n\nWhat's new.\n\n<!-- nevera-version-code: 442 -->\n"
        assertEquals(442, UpdateRelease.versionCodeFromNotes(notes))
        assertEquals("## Nevera\n\nWhat's new.", UpdateRelease.stripMarker(notes))
        assertNull(UpdateRelease.versionCodeFromNotes("no marker here"))
        assertNull(UpdateRelease.versionCodeFromNotes(null))
    }

    @Test
    fun `a higher version code is newer even when the name went down`() {
        assertTrue(UpdateRelease.isNewer("0.1-beta2", "4.4.0", latestCode = 442, currentCode = 440))
    }

    @Test
    fun `the same or a lower version code is not newer`() {
        assertFalse(UpdateRelease.isNewer("0.2", "0.1-beta", latestCode = 441, currentCode = 441))
        assertFalse(UpdateRelease.isNewer("0.2", "0.1-beta", latestCode = 440, currentCode = 441))
    }

    @Test
    fun `without a marker the names are compared as before`() {
        assertTrue(UpdateRelease.isNewer("1.10", "1.9", latestCode = null, currentCode = 1))
        assertTrue(UpdateRelease.isNewer("1.6.1", "1.6.1-beta", latestCode = null, currentCode = 1))
        assertFalse(UpdateRelease.isNewer("1.6.1-beta", "1.6.1", latestCode = null, currentCode = 1))
        assertFalse(UpdateRelease.isNewer("0.1-beta", "4.4.0", latestCode = null, currentCode = 1))
    }
}
