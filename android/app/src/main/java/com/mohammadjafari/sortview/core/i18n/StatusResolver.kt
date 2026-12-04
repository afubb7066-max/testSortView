package com.mohammadjafari.sortview.core.i18n

import android.content.Context
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.StatusMessage

/**
 * Resolve + format a [StatusMessage] against Android resources. Domain
 * [MsgKey] values must be resolved through the explicit UI mapping in
 * `ui/I18n.kt`; Android-only callers continue passing generated resource IDs.
 */
fun Context.resolveStatus(
    msg: StatusMessage?,
    resourceIdFor: (MsgKey) -> Int = { key ->
        error("MsgKey $key must be resolved through the Android UI resource map")
    },
): String {
    if (msg == null) return ""
    val sb = StringBuilder()
    for (part in msg.parts) {
        val id = part.msgKey?.let(resourceIdFor) ?: part.res
        var text = getString(id)
        for ((key, value) in part.args) {
            text = text.replace("{$key}", value.toString())
        }
        sb.append(text)
    }
    return sb.toString()
}
