package com.mohammadjafari.sortview.ui.feed

import com.mohammadjafari.sortview.core.model.SortFile
import com.mohammadjafari.sortview.media.MediaGroup

/** Transport-stream files stay on poster cards until the probe confirms video playback. */
internal fun playsAsFeedMediaVideo(file: SortFile, videoVerdicts: Map<String, Boolean>): Boolean =
    if (file.ext.lowercase() == "ts") videoVerdicts[file.path] ?: false else true

/** Whether the current page should receive media-player gestures and controls. */
internal fun isFeedMediaPage(file: SortFile?, videoVerdicts: Map<String, Boolean>): Boolean =
    file?.let {
        (it.group == MediaGroup.VIDEO && playsAsFeedMediaVideo(it, videoVerdicts)) ||
            it.group == MediaGroup.AUDIO
    } == true
