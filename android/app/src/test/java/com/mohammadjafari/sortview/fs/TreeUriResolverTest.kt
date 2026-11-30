package com.mohammadjafari.sortview.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * v1.4.0: the system folder picker hands back tree Uris
 * (ACTION_OPEN_DOCUMENT_TREE) whose document id must be split and mapped
 * onto real filesystem paths — internal storage (`primary:`), the
 * Documents shortcut (`home:`) and removable volumes addressed by their
 * FAT UUID (`9016-4EF8:…`). These tests pin the pure parsing/mapping
 * contracts of [TreeUriResolver] (no Android framework classes).
 */
class TreeUriResolverTest {

    private fun split(id: String) = TreeUriResolver.splitTreeDocumentId(id)

    @Test
    fun `splits the primary storage root`() {
        val p = split("primary:")!!
        assertEquals("primary", p.volumeId)
        assertEquals("", p.relativePath)
    }

    @Test
    fun `splits primary with a relative path`() {
        val p = split("primary:DCIM/Camera")!!
        assertEquals("primary", p.volumeId)
        assertEquals("DCIM/Camera", p.relativePath)
    }

    @Test
    fun `splits the home volume`() {
        val p = split("home:Notes")!!
        assertEquals("home", p.volumeId)
        assertEquals("Notes", p.relativePath)
    }

    @Test
    fun `splits an SD card volume root by UUID`() {
        val p = split("9016-4EF8:")!!
        assertEquals("9016-4EF8", p.volumeId)
        assertEquals("", p.relativePath)
    }

    @Test
    fun `splits an SD card volume with a nested path`() {
        val p = split("9016-4EF8:Photos/2026")!!
        assertEquals("9016-4EF8", p.volumeId)
        assertEquals("Photos/2026", p.relativePath)
    }

    @Test
    fun `trims stray slashes of the relative part`() {
        assertEquals("DCIM", split("primary:/DCIM/")!!.relativePath)
    }

    @Test
    fun `rejects malformed document ids`() {
        assertNull(split("no-colon-here"))
        assertNull(split(":DCIM"))
        assertNull(split(":"))
        assertNull(split(""))
    }

    @Test
    fun `maps primary and home roots`() {
        val primary = File("/tmp/primary")
        val home = File("/tmp/primary/Documents")
        assertEquals(
            File(primary, "DCIM/Camera").path,
            TreeUriResolver.resolveWith(
                TreeUriResolver.TreeParts("primary", "DCIM/Camera"),
                primary, home, emptyMap(),
            )!!.path,
        )
        assertEquals(
            primary.path,
            TreeUriResolver.resolveWith(
                TreeUriResolver.TreeParts("primary", ""),
                primary, home, emptyMap(),
            )!!.path,
        )
        assertEquals(
            File(home, "Notes").path,
            TreeUriResolver.resolveWith(
                TreeUriResolver.TreeParts("home", "Notes"),
                primary, home, emptyMap(),
            )!!.path,
        )
    }

    @Test
    fun `maps an SD volume case-insensitively`() {
        val sd = File("/tmp/sdcard")
        assertEquals(
            File(sd, "Photos/2026").path,
            TreeUriResolver.resolveWith(
                TreeUriResolver.TreeParts("9016-4EF8", "Photos/2026"),
                File("/tmp/primary"),
                File("/tmp/primary/Documents"),
                mapOf("9016-4ef8" to sd),
            )!!.path,
        )
    }

    @Test
    fun `unknown volume resolves to null`() {
        assertNull(
            TreeUriResolver.resolveWith(
                TreeUriResolver.TreeParts("FFFF-FFFF", "Photos"),
                File("/tmp/primary"),
                File("/tmp/primary/Documents"),
                mapOf("9016-4EF8" to File("/tmp/sdcard")),
            ),
        )
    }
}
