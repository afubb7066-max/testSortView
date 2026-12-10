package com.mohammadjafari.sortview.core.model

/** Physical edge used for the feed action rail. */
object FeedRailPosition {
    const val RIGHT = "right"
    const val LEFT = "left"

    /** Unknown or absent values deliberately fall back to the physical right edge. */
    fun normalize(value: String?): String = if (value == LEFT) LEFT else RIGHT
}
