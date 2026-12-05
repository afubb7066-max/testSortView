package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup
import org.junit.Assert.assertEquals
import org.junit.Test

class IntegritySelectionPolicyTest {

    private fun finding(
        path: String,
        kind: MediaGroup,
        status: IntegrityStatus = IntegrityStatus.DEFINITELY_CORRUPT,
    ) = IntegrityFinding(
        path = path,
        name = path.substringAfterLast('/'),
        sizeBytes = 100L,
        lastModified = 1L,
        result = ProbeResult(kind, status),
    )

    @Test
    fun onlyDefinitelyCorruptImagesAndVideosArePreselected() {
        val state = IntegrityScanState(
            definitelyCorrupt = listOf(
                finding("/image.jpg", MediaGroup.IMAGE),
                finding("/clip.mp4", MediaGroup.VIDEO),
                finding("/notes.pdf", MediaGroup.DOC),
                finding("/archive.zip", MediaGroup.ARCHIVE),
                finding("/sound.mp3", MediaGroup.AUDIO),
                finding("/misbucketed-suspect.mp4", MediaGroup.VIDEO, IntegrityStatus.SUSPECT),
            ),
            suspect = listOf(finding("/ambiguous.mp4", MediaGroup.VIDEO)),
        )

        assertEquals(
            linkedSetOf("/image.jpg", "/clip.mp4"),
            autoSelectDefinitelyCorruptMedia(state),
        )
    }

    @Test
    fun failedScanNeverPreselectsPartialFindings() {
        val state = IntegrityScanState(
            failed = true,
            definitelyCorrupt = listOf(finding("/partial.mp4", MediaGroup.VIDEO)),
        )

        assertEquals(emptySet<String>(), autoSelectDefinitelyCorruptMedia(state))
    }
}
