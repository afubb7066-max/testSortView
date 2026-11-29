package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.ui.typeAllowed
import com.mohammadjafari.sortview.ui.typeBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v1.3.0 regression tests for the feed file-type filter.
 *
 * The v1.2.0 filter tested `group.name in filter` against the four chips
 * IMAGE/VIDEO/AUDIO/OTHER — but MediaGroup has NINE members, so un-ticking
 * ONE chip (e.g. AUDIO) silently dropped every PDF (DOC), archive
 * (ARCHIVE), code (CODE), subtitle (SUB) and EXE file EVEN WITH the
 * "Other" chip still ticked. The bucket mapping in [typeBucket] is the fix
 * and these tests pin it.
 */
class FeedTypeFilterTest {

    @Test
    fun `media groups keep their own bucket`() {
        assertEquals("IMAGE", typeBucket(MediaGroup.IMAGE))
        assertEquals("VIDEO", typeBucket(MediaGroup.VIDEO))
        assertEquals("AUDIO", typeBucket(MediaGroup.AUDIO))
    }

    @Test
    fun `every non-media group maps to OTHER`() {
        assertEquals("OTHER", typeBucket(MediaGroup.DOC))
        assertEquals("OTHER", typeBucket(MediaGroup.ARCHIVE))
        assertEquals("OTHER", typeBucket(MediaGroup.CODE))
        assertEquals("OTHER", typeBucket(MediaGroup.SUB))
        assertEquals("OTHER", typeBucket(MediaGroup.EXE))
        assertEquals("OTHER", typeBucket(MediaGroup.OTHER))
    }

    @Test
    fun `empty filter means everything passes`() {
        MediaGroup.entries.forEach { group ->
            assertTrue(typeAllowed(group, emptyList()))
        }
    }

    @Test
    fun `un-ticking audio keeps pdfs and archives visible when OTHER is ticked`() {
        // The v1.2.0 device bug: filter = [IMAGE, VIDEO, OTHER] after
        // un-ticking AUDIO must NOT hide DOC/ARCHIVE/CODE/SUB/EXE files.
        val filter = listOf("IMAGE", "VIDEO", "OTHER")
        assertTrue(typeAllowed(MediaGroup.DOC, filter))
        assertTrue(typeAllowed(MediaGroup.ARCHIVE, filter))
        assertTrue(typeAllowed(MediaGroup.CODE, filter))
        assertTrue(typeAllowed(MediaGroup.SUB, filter))
        assertTrue(typeAllowed(MediaGroup.EXE, filter))
        assertTrue(typeAllowed(MediaGroup.OTHER, filter))
        assertTrue(typeAllowed(MediaGroup.IMAGE, filter))
        assertTrue(typeAllowed(MediaGroup.VIDEO, filter))
        // Audio really is filtered out.
        assertFalse(typeAllowed(MediaGroup.AUDIO, filter))
    }

    @Test
    fun `only OTHER ticked hides media but keeps documents`() {
        val filter = listOf("OTHER")
        assertFalse(typeAllowed(MediaGroup.IMAGE, filter))
        assertFalse(typeAllowed(MediaGroup.VIDEO, filter))
        assertFalse(typeAllowed(MediaGroup.AUDIO, filter))
        assertTrue(typeAllowed(MediaGroup.DOC, filter))
        assertTrue(typeAllowed(MediaGroup.ARCHIVE, filter))
    }
}
