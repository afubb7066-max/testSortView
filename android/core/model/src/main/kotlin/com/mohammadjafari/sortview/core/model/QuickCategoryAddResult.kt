package com.mohammadjafari.sortview.core.model

/** Result of the quick-create category action, mapped to localized UI feedback by the app. */
enum class QuickCategoryAddResult {
    ADDED,
    EMPTY_NAME,
    EMPTY_DESTINATION,
    INVALID_DESTINATION,
    DUPLICATE,
}
