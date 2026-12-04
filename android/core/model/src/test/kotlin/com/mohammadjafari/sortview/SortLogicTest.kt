package com.mohammadjafari.sortview

import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.PreviewKind
import com.mohammadjafari.sortview.core.model.computePdfRenderDimensions
import com.mohammadjafari.sortview.core.model.formatCategoryChipLabel
import com.mohammadjafari.sortview.core.model.formatFolderTitle
import com.mohammadjafari.sortview.core.model.formatPlaybackPositionMs
import com.mohammadjafari.sortview.core.model.formatPreviewLine
import com.mohammadjafari.sortview.core.model.readTextLinesLimited
import com.mohammadjafari.sortview.core.model.resolveCategoryDialogInitialValues
import com.mohammadjafari.sortview.core.model.resolvePreviewKind
import com.mohammadjafari.sortview.core.model.resolveSwipeTargetCategory
import com.mohammadjafari.sortview.media.MediaGroup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Pure-JVM tests for `SortLogic.kt` helpers extracted from `SortScreen`,
 * `PreviewDialog`, and `HomeSetupScreen`.
 */
class SortLogicTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun resolvePreviewKindCoversEveryBranch() {
        assertEquals(PreviewKind.VIDEO, resolvePreviewKind(true, "mp4", MediaGroup.VIDEO))
        assertEquals(PreviewKind.LOADING, resolvePreviewKind(null, "mp4", MediaGroup.VIDEO))
        assertEquals(PreviewKind.AUDIO, resolvePreviewKind(false, "MP3", MediaGroup.AUDIO))
        assertEquals(PreviewKind.IMAGE, resolvePreviewKind(false, "jpg", MediaGroup.IMAGE))
        assertEquals(PreviewKind.IMAGE, resolvePreviewKind(false, "GIF", MediaGroup.OTHER))
        assertEquals(PreviewKind.PDF, resolvePreviewKind(false, "PDF", MediaGroup.DOC))
        assertEquals(PreviewKind.TEXT, resolvePreviewKind(false, "py", MediaGroup.CODE))
        assertEquals(PreviewKind.TEXT, resolvePreviewKind(false, "txt", MediaGroup.DOC))
        assertEquals(PreviewKind.TEXT, resolvePreviewKind(false, "srt", MediaGroup.SUB))
        assertEquals(PreviewKind.STATIC, resolvePreviewKind(false, "zip", MediaGroup.ARCHIVE))
    }

    @Test
    fun computePdfRenderDimensionsPreservesAspectAndCapsBounds() {
        assertEquals(1440 to 720, computePdfRenderDimensions(200, 100))
        assertEquals(720 to 1440, computePdfRenderDimensions(100, 200))
        assertEquals(1440 to 1440, computePdfRenderDimensions(0, -5))
        assertEquals(1000 to 500, computePdfRenderDimensions(4000, 2000, targetMaxPx = 1000, hardCapPx = 1000))
    }

    @Test
    fun readTextLinesLimitedReadsFullTruncatesByLinesAndBytesAndHandlesMissing() {
        val small = tmp.newFile("small.txt").apply { writeText("a\nb\nc") }
        assertEquals(listOf("a", "b", "c"), readTextLinesLimited(small.absolutePath))

        val manyLines = tmp.newFile("lines.txt").apply {
            writeText((1..10).joinToString("\n") { "line$it" })
        }
        assertEquals(
            listOf("line1", "line2", "line3", "…"),
            readTextLinesLimited(manyLines.absolutePath, maxBytes = 10_000, maxLines = 3),
        )

        val largeBytes = tmp.newFile("bytes.txt").apply {
            writeText("1234567890\n1234567890\n1234567890")
        }
        assertEquals(
            listOf("1234567890", "1234567890", "…"),
            readTextLinesLimited(largeBytes.absolutePath, maxBytes = 15, maxLines = 100),
        )

        assertNull(readTextLinesLimited(File(tmp.root, "missing.txt").absolutePath))
    }

    @Test
    fun formatPreviewLineNumbersNormalLinesAndPreservesEllipsis() {
        assertEquals("     1  hello", formatPreviewLine(0, "hello"))
        assertEquals("    42  world", formatPreviewLine(41, "world"))
        assertEquals("…", formatPreviewLine(99, "…"))
    }

    @Test
    fun formatPlaybackPositionMsHandlesZeroNegativeAndMinutes() {
        assertEquals("0:00", formatPlaybackPositionMs(0L))
        assertEquals("0:00", formatPlaybackPositionMs(-5000L))
        assertEquals("0:09", formatPlaybackPositionMs(9_999L))
        assertEquals("2:05", formatPlaybackPositionMs(125_000L))
    }

    @Test
    fun formatCategoryChipLabelAddsDigitBadgeForFirstTenAndIsolatesRtl() {
        assertEquals("\u20660: Photos\u2069", formatCategoryChipLabel(0, "Photos"))
        assertEquals("\u20669: Docs\u2069", formatCategoryChipLabel(9, "Docs"))
        assertEquals("\u2066Extra\u2069", formatCategoryChipLabel(10, "Extra"))
        assertEquals("\u2066Neg\u2069", formatCategoryChipLabel(-1, "Neg"))
    }

    @Test
    fun formatFolderTitleAppliesFallbackAndRecursiveSuffix() {
        assertEquals("None", formatFolderTitle("", true, "None", " • rec"))
        assertEquals("/tmp/a", formatFolderTitle("/tmp/a", false, "None", " • rec"))
        assertEquals("/tmp/a • rec", formatFolderTitle("/tmp/a", true, "None", " • rec"))
    }

    @Test
    fun resolveCategoryDialogInitialValuesHonorsDraftThenExisting() {
        val cats = listOf(Category("Photos", "/p"), Category("Videos", "/v"))
        assertEquals("Videos" to "/v", resolveCategoryDialogInitialValues(1, cats, null, null))
        assertEquals("Draft" to "/v", resolveCategoryDialogInitialValues(1, cats, "Draft", null))
        assertEquals("" to "", resolveCategoryDialogInitialValues(-1, cats, null, null))
        assertEquals("New" to "/n", resolveCategoryDialogInitialValues(-1, cats, "New", "/n"))
    }

    @Test
    fun resolveSwipeTargetCategoryMatchesCanonicalPath() {
        val dirA = tmp.newFolder("catA")
        val dirB = tmp.newFolder("catB")
        val cats = listOf(Category("A", dirA.absolutePath), Category("B", dirB.absolutePath))

        assertEquals(cats[1], resolveSwipeTargetCategory(dirB.absolutePath + "/.", cats))
        assertNull(resolveSwipeTargetCategory(null, cats))
        assertNull(resolveSwipeTargetCategory("", cats))
        assertNull(resolveSwipeTargetCategory(File(tmp.root, "other").absolutePath, cats))
    }
}
