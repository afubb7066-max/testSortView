package com.mohammadjafari.sortview.ui

import android.content.Context
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.media.SystemPlayerError

/** Keep Android string resources at the presentation boundary. */
internal fun SystemPlayerError.toLocalizedMessage(context: Context): String =
    context.getString(
        when (this) {
            SystemPlayerError.FILE_NOT_FOUND -> R.string.err_file_not_found
            SystemPlayerError.UNKNOWN_FILE_TYPE -> R.string.err_unknown_file_type
            SystemPlayerError.NO_COMPATIBLE_APP -> R.string.err_no_compatible_app
            SystemPlayerError.OPEN_FAILED -> R.string.err_open_failed
        },
    )
