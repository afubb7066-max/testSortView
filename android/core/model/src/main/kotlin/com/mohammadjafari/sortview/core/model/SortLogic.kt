package com.mohammadjafari.sortview.core.model

import com.mohammadjafari.sortview.fs.Paths
import com.mohammadjafari.sortview.media.ANIM_EXTS
import com.mohammadjafari.sortview.media.AUDIO_EXTS
import com.mohammadjafari.sortview.media.MediaGroup
import com.mohammadjafari.sortview.media.TEXT_PREVIEW_EXTS
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.util.Locale

/**
 * Pure-JVM helpers extracted from `SortScreen`, `PreviewDialog`, and
 * `HomeSetupScreen` (Phase 4C/4D/4E).
 */

/** Which pane [PreviewDialog] should display for a file. */
enum class PreviewKind {
    VIDEO,
    LOADING,
    AUDIO,
    IMAGE,
    PDF,
    TEXT,
    STATIC,
}

/** Classifies a file into its [PreviewKind] using the IO-resolved video check and extension. */
fun resolvePreviewKind(
    videoResolved: Boolean?,
    ext: String,
    group: MediaGroup,
): PreviewKind {
    val lower = ext.lowercase(Locale.ROOT)
    return when {
        videoResolved == true -> PreviewKind.VIDEO
        videoResolved == null -> PreviewKind.LOADING
        lower in AUDIO_EXTS -> PreviewKind.AUDIO
        group == MediaGroup.IMAGE || lower in ANIM_EXTS -> PreviewKind.IMAGE
        lower == "pdf" -> PreviewKind.PDF
        lower in TEXT_PREVIEW_EXTS -> PreviewKind.TEXT
        else -> PreviewKind.STATIC
    }
}

/**
 * Aspect-preserving target bitmap dimensions for rendering one PDF page,
 * bounded to `[1, hardCapPx]` on each axis.
 */
fun computePdfRenderDimensions(
    pageWidth: Int,
    pageHeight: Int,
    targetMaxPx: Int = 1440,
    hardCapPx: Int = 2000,
): Pair<Int, Int> {
    val safeW = pageWidth.coerceAtLeast(1)
    val safeH = pageHeight.coerceAtLeast(1)
    val maxSide = maxOf(safeW, safeH)
    val scale = targetMaxPx.toFloat() / maxSide.toFloat()
    val w = (safeW * scale).toInt().coerceIn(1, hardCapPx)
    val h = (safeH * scale).toInt().coerceIn(1, hardCapPx)
    return w to h
}

/**
 * Bounded UTF-8 text preview read: at most [maxBytes] characters and [maxLines]
 * lines so huge logs cannot freeze preview. Returns `null` when unreadable.
 */
fun readTextLinesLimited(
    path: String,
    maxBytes: Int = 300 * 1024,
    maxLines: Int = 3000,
): List<String>? {
    val out = mutableListOf<String>()
    return try {
        FileInputStream(path).use { fis ->
            BufferedReader(InputStreamReader(fis, Charsets.UTF_8)).use { br ->
                var consumed = 0
                while (out.size < maxLines) {
                    val line = br.readLine() ?: return out
                    consumed += line.length + 1
                    out.add(line)
                    if (consumed > maxBytes) {
                        out.add("…")
                        return out
                    }
                }
                out.add("…")
                out
            }
        }
    } catch (_: Exception) {
        null
    }
}

/** Formats one monospace line of the text preview (1-based line number, or ellipsis marker). */
fun formatPreviewLine(index: Int, line: String): String =
    if (line == "…") line else String.format(Locale.US, "%6d  %s", index + 1, line)

/** Formats a media playback position or duration in milliseconds as `"m:ss"`. */
fun formatPlaybackPositionMs(ms: Long): String {
    val total = (ms / 1000L).toInt().coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}

/**
 * Isolates a category chip/row label with Unicode FSI/PDI (`U+2066`..`U+2069`)
 * so RTL layouts never flip `"0: Photos"` into `"Photos :0"`; only the first 10
 * categories carry a `0..9` digit badge.
 */
fun formatCategoryChipLabel(index: Int, name: String): String =
    if (index in 0..9) "\u2066$index: $name\u2069" else "\u2066$name\u2069"

/** Formats the active source-folder header label with optional recursive suffix. */
fun formatFolderTitle(
    candidateFolder: String,
    includeSubfolders: Boolean,
    emptyFallback: String,
    recursiveSuffix: String,
): String = if (candidateFolder.isEmpty()) {
    emptyFallback
} else {
    candidateFolder + if (includeSubfolders) recursiveSuffix else ""
}

/** Resolves the initial `(name, path)` pair shown inside the add/edit category dialog. */
fun resolveCategoryDialogInitialValues(
    editingIndex: Int,
    categories: List<Category>,
    draftName: String?,
    draftPath: String?,
): Pair<String, String> {
    val editing = editingIndex >= 0
    val existing = if (editing) categories.getOrNull(editingIndex) else null
    val name = draftName ?: existing?.name.orEmpty()
    val path = draftPath ?: existing?.path.orEmpty()
    return name to path
}

/** Finds the category whose folder matches [currentPath] via canonical `Paths.samePath`. */
fun resolveSwipeTargetCategory(
    currentPath: String?,
    categories: List<Category>,
): Category? {
    val target = currentPath?.takeIf { it.isNotEmpty() } ?: return null
    val targetFile = File(target)
    return categories.firstOrNull { Paths.samePath(File(it.path), targetFile) }
}
