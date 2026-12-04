package com.mohammadjafari.sortview.core.model

/**
 * Pure status message model with the desktop "{x}" placeholder style
 * (compatibility contract #6): string resources keep canonical English
 * (values/) and Persian (values-fa/) texts, and `{x}` tokens are substituted
 * via [com.mohammadjafari.sortview.core.i18n.resolveStatus].
 *
 * Pure JVM (zero Android/AndroidX dependencies).
 */
data class StatusPart(val res: Int, val args: List<Pair<String, Any>> = emptyList())

data class StatusMessage(val parts: List<StatusPart>)

fun statusOf(res: Int, vararg args: Pair<String, Any>): StatusMessage =
    StatusMessage(listOf(StatusPart(res, args.toList())))

/** Concatenate messages without separator, matching desktop status.setText(a + b). */
operator fun StatusMessage.plus(other: StatusMessage): StatusMessage =
    StatusMessage(parts + other.parts)
