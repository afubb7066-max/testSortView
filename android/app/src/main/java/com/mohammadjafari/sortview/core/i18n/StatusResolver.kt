package com.mohammadjafari.sortview.core.i18n

import android.content.Context
import com.mohammadjafari.sortview.core.model.StatusMessage

/** Resolve + format a [StatusMessage] for display against Android string resources. */
fun Context.resolveStatus(msg: StatusMessage?): String {
    if (msg == null) return ""
    val sb = StringBuilder()
    for (part in msg.parts) {
        var text = getString(part.res)
        for ((key, value) in part.args) {
            text = text.replace("{$key}", value.toString())
        }
        sb.append(text)
    }
    return sb.toString()
}
