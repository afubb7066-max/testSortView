package com.mohammadjafari.sortview.core.controller

/** Observer for folder-scan boundaries, used by work that starts after a listing is ready. */
interface FolderScanLifecycle {
    fun onScanStarted(folderPath: String)
    fun onListingReady(folderPath: String)

    companion object {
        val NONE: FolderScanLifecycle = object : FolderScanLifecycle {
            override fun onScanStarted(folderPath: String) = Unit
            override fun onListingReady(folderPath: String) = Unit
        }
    }
}
