package com.mohammadjafari.sortview.core.controller

/** Toggle one optional action shortcut without depending on a potentially stale UI snapshot. */
fun FeedController.toggleFeedQuickShortcut(id: String) {
    val selected = feedPrefs.value.quickShortcuts
    setFeedQuickShortcuts(if (id in selected) selected - id else selected + id)
}
