package com.mohammadjafari.sortview.ui

import android.content.Context
import androidx.annotation.StringRes
import com.mohammadjafari.sortview.core.i18n.resolveStatus as coreResolveStatus
import com.mohammadjafari.sortview.core.model.plus as corePlus
import com.mohammadjafari.sortview.core.model.statusOf as coreStatusOf

/**
 * Compatibility forwarders inside `ui` pointing downward to `core.model` and
 * `core.i18n` so legacy UI screens compile without import churn while all
 * non-UI layers (controllers, services, core) import `core.*` directly.
 */
typealias StatusPart = com.mohammadjafari.sortview.core.model.StatusPart
typealias StatusMessage = com.mohammadjafari.sortview.core.model.StatusMessage
typealias SortFile = com.mohammadjafari.sortview.core.model.SortFile
typealias SortUiState = com.mohammadjafari.sortview.core.model.SortUiState
typealias CategoryMenuAction = com.mohammadjafari.sortview.core.model.CategoryMenuAction

fun statusOf(@StringRes res: Int, vararg args: Pair<String, Any>): StatusMessage =
    coreStatusOf(res, *args)

operator fun StatusMessage.plus(other: StatusMessage): StatusMessage =
    this.corePlus(other)

fun Context.resolveStatus(msg: StatusMessage?): String =
    this.coreResolveStatus(msg)
