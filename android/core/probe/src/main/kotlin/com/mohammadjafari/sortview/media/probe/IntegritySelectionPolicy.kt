package com.mohammadjafari.sortview.media.probe

import com.mohammadjafari.sortview.media.MediaGroup

/**
 * Default preselection for the integrity screen. Only proven corrupt images
 * and videos are selected; every ambiguous finding remains manual-review only.
 */
fun autoSelectDefinitelyCorruptMedia(state: IntegrityScanState): Set<String> {
    if (state.failed) return emptySet()
    return state.definitelyCorrupt.asSequence()
        .filter { it.result.status == IntegrityStatus.DEFINITELY_CORRUPT }
        .filter { it.result.kind == MediaGroup.IMAGE || it.result.kind == MediaGroup.VIDEO }
        .map { it.path }
        .toCollection(LinkedHashSet())
}
