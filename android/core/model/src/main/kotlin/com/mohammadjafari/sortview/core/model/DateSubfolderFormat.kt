package com.mohammadjafari.sortview.core.model

import java.util.Locale

/** Persisted date-based destination layout choices; names are the android_prefs.json keys. */
enum class DateSubfolderFormat {
    OFF,
    YYYY,
    YYYY_MM,
    YYYY_SLASH_MM,
    YYYY_MM_DD;

    companion object {
        fun fromStorageKey(value: String?): DateSubfolderFormat =
            values().firstOrNull { it.name == value?.trim()?.uppercase(Locale.ROOT) } ?: OFF
    }
}
