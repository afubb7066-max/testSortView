package com.mohammadjafari.sortview.ui

import android.content.Context
import androidx.annotation.StringRes
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.i18n.resolveStatus as coreResolveStatus
import com.mohammadjafari.sortview.core.model.MsgKey
import com.mohammadjafari.sortview.core.model.plus as corePlus
import com.mohammadjafari.sortview.core.model.statusOf as coreStatusOf

/**
 * Compatibility forwarders inside `ui` pointing downward to `core.model` and
 * `core.i18n` so legacy UI screens compile without import churn. The explicit
 * [MsgKey] mapping lives here, at the Android resource boundary.
 */
typealias StatusPart = com.mohammadjafari.sortview.core.model.StatusPart
typealias StatusMessage = com.mohammadjafari.sortview.core.model.StatusMessage
typealias SortFile = com.mohammadjafari.sortview.core.model.SortFile
typealias SortUiState = com.mohammadjafari.sortview.core.model.SortUiState
typealias CategoryMenuAction = com.mohammadjafari.sortview.core.model.CategoryMenuAction

fun statusOf(@StringRes res: Int, vararg args: Pair<String, Any>): StatusMessage =
    coreStatusOf(res, *args)

fun statusOf(key: MsgKey, vararg args: Pair<String, Any>): StatusMessage =
    coreStatusOf(key, *args)

operator fun StatusMessage.plus(other: StatusMessage): StatusMessage =
    this.corePlus(other)

fun Context.resolveStatus(msg: StatusMessage?): String =
    this.coreResolveStatus(msg, ::msgKeyResourceId)

/** Exhaustive app-side bridge from JVM message keys to generated Android IDs. */
@StringRes
internal fun msgKeyResourceId(key: MsgKey): Int = when (key) {
    MsgKey.ERR_AVATAR_FAILED -> R.string.err_avatar_failed
    MsgKey.ERR_INVALID_FOLDER -> R.string.err_invalid_folder
    MsgKey.ERR_INVALID_CATEGORY_DESTINATION -> R.string.err_invalid_category_destination
    MsgKey.ERR_NO_SUBFOLDERS -> R.string.err_no_subfolders
    MsgKey.ERR_NO_CATEGORY_ASSIGNED -> R.string.err_no_category_assigned
    MsgKey.ERR_NO_SETS -> R.string.err_no_sets
    MsgKey.ERR_PATH_EMPTY -> R.string.err_path_empty
    MsgKey.ERR_PATH_RELATIVE -> R.string.err_path_relative
    MsgKey.ERR_SET_EXPORT -> R.string.err_set_export
    MsgKey.ERR_SET_IMPORT -> R.string.err_set_import
    MsgKey.ERR_SET_LOAD -> R.string.err_set_load
    MsgKey.ERR_SET_NO_VALID -> R.string.err_set_no_valid
    MsgKey.ERR_SET_NO_VALID_FILE -> R.string.err_set_no_valid_file
    MsgKey.ERR_SET_SAVE -> R.string.err_set_save
    MsgKey.ERR_THUMB_CLEAR -> R.string.err_thumb_clear
    MsgKey.FEED_LOADING_FOLDER -> R.string.feed_loading_folder
    MsgKey.MSG_AVATAR_SAVED -> R.string.msg_avatar_saved
    MsgKey.MSG_CANCELLATION_REQUESTED -> R.string.msg_cancellation_requested
    MsgKey.MSG_CATEGORIES_ADDED_N -> R.string.msg_categories_added_n
    MsgKey.MSG_CATEGORY_ADDED -> R.string.msg_category_added
    MsgKey.MSG_CATEGORY_EDITED -> R.string.msg_category_edited
    MsgKey.MSG_CATEGORY_ORDER_CHANGED -> R.string.msg_category_order_changed
    MsgKey.MSG_CATEGORY_PATH_EMPTY -> R.string.msg_category_path_empty
    MsgKey.MSG_CATEGORY_REMOVED -> R.string.msg_category_removed
    MsgKey.MSG_ERROR_MOVING -> R.string.msg_error_moving
    MsgKey.MSG_EXPORTED_TO -> R.string.msg_exported_to
    MsgKey.MSG_FOLDER_NOT_EXIST -> R.string.msg_folder_not_exist
    MsgKey.MSG_IMPORTED_N -> R.string.msg_imported_n
    MsgKey.MSG_IMPORTING_SET -> R.string.msg_importing_set
    MsgKey.MSG_INVALID_CATEGORY_INDEX -> R.string.msg_invalid_category_index
    MsgKey.MSG_INVALID_DESTINATION_TRANSFER -> R.string.msg_invalid_destination_transfer
    MsgKey.MSG_MOVED_AS_NAME -> R.string.msg_moved_as_name
    MsgKey.MSG_MOVING_NAME -> R.string.msg_moving_name
    MsgKey.MSG_NO_FILES_QUEUED -> R.string.msg_no_files_queued
    MsgKey.MSG_NO_FILES_SELECTED -> R.string.msg_no_files_selected
    MsgKey.MSG_NO_NEW_FILES_QUEUED -> R.string.msg_no_new_files_queued
    MsgKey.MSG_NOTHING_NO_LONGER_IN_CATEGORY -> R.string.msg_nothing_no_longer_in_category
    MsgKey.MSG_NOTHING_STILL_IN_CATEGORY -> R.string.msg_nothing_still_in_category
    MsgKey.MSG_NOTHING_TO_UNDO -> R.string.msg_nothing_to_undo
    MsgKey.MSG_PLEASE_SELECT_FOLDER -> R.string.msg_please_select_folder
    MsgKey.MSG_PREPARING_TRANSFER -> R.string.msg_preparing_transfer
    MsgKey.MSG_QUEUED_N -> R.string.msg_queued_n
    MsgKey.MSG_READY -> R.string.msg_ready
    MsgKey.MSG_SCAN_FAILED -> R.string.msg_scan_failed
    MsgKey.MSG_SCANNING_FOLDER -> R.string.msg_scanning_folder
    MsgKey.MSG_SEND_CANCELLED -> R.string.msg_send_cancelled
    MsgKey.MSG_SET_LOADED -> R.string.msg_set_loaded
    MsgKey.MSG_SET_SAVED -> R.string.msg_set_saved
    MsgKey.MSG_SKIPPED_N -> R.string.msg_skipped_n
    MsgKey.MSG_THUMB_CLEARED -> R.string.msg_thumb_cleared
    MsgKey.MSG_TRANSFER_FINISHED -> R.string.msg_transfer_finished
    MsgKey.MSG_UNDO_JOURNAL_WRITE_FAILED -> R.string.msg_undo_journal_write_failed
    MsgKey.MSG_UNDO_NOT_SAFE -> R.string.msg_undo_not_safe
    MsgKey.MSG_UNDO_RECOVERY_INCOMPLETE -> R.string.msg_undo_recovery_incomplete
    MsgKey.MSG_UNDOING_LAST_MOVE -> R.string.msg_undoing_last_move
    MsgKey.MSG_UNDONE_BACK_MOVED -> R.string.msg_undone_back_moved
    MsgKey.MSG_UNDONE_BACK_N -> R.string.msg_undone_back_n
    MsgKey.MSG_UNDONE_RESTORED_KEPT -> R.string.msg_undone_restored_kept
    MsgKey.STATUS_FOUND_N -> R.string.status_found_n
    MsgKey.STATUS_SCAN_READY_CACHE -> R.string.status_scan_ready_cache
    MsgKey.STATUS_SCAN_READY_STATS -> R.string.status_scan_ready_stats
}
