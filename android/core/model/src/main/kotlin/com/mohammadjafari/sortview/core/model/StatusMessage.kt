package com.mohammadjafari.sortview.core.model

/**
 * Pure status message model with the desktop "{x}" placeholder style
 * (compatibility contract #6). Android resource IDs are resolved only at the
 * presentation boundary; controllers can use [MsgKey] without importing `R`.
 */
data class StatusPart(
    /** Existing Android `R.string` ID; zero when [msgKey] is supplied. */
    val res: Int,
    val args: List<Pair<String, Any>> = emptyList(),
    /** Platform-neutral domain key, null for existing Android-ID callers. */
    val msgKey: MsgKey? = null,
)

data class StatusMessage(val parts: List<StatusPart>)

/** Compatibility entry point for Android UI/service code that already has an R ID. */
fun statusOf(res: Int, vararg args: Pair<String, Any>): StatusMessage =
    StatusMessage(listOf(StatusPart(res, args.toList())))

/** Platform-neutral entry point for domain status messages. */
fun statusOf(key: MsgKey, vararg args: Pair<String, Any>): StatusMessage =
    StatusMessage(listOf(StatusPart(res = 0, args = args.toList(), msgKey = key)))

/** Concatenate messages without separator, matching desktop status.setText(a + b). */
operator fun StatusMessage.plus(other: StatusMessage): StatusMessage =
    StatusMessage(parts + other.parts)
