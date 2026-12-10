package com.mccal.folio

import android.content.Context

/** Categories that say nothing about what an app is, so a folder is never named after them. */
private val NOT_A_KIND = setOf(LibraryCategory.SUGGESTIONS, LibraryCategory.RECENTLY_ADDED, LibraryCategory.HIDDEN, LibraryCategory.OTHER)

/**
 * Fold Duo: names a new folder the way iOS does, after the kind of app in it: the category both apps share, else the one of
 * the app it was dropped on, else [fallback] ("Folder").
 */
internal fun iosFolderTitle(context: Context, carried: AppEntry?, target: AppEntry?, fallback: String): String {
    val pm = context.packageManager
    fun kind(app: AppEntry?) = app?.let { runCatching { LibraryCategory.of(pm, it.packageName) }.getOrNull() }?.takeIf { it !in NOT_A_KIND }
    val a = kind(carried); val b = kind(target)
    val pick = if (a != null && a == b) a else b ?: a
    return pick?.let { context.getString(it.title) } ?: fallback
}

/** Fold Duo: no Create Folder / Add to Folder in an app's long-press menu (iPhone has none). */
internal const val FOLDERS_FROM_MENU = false

/** How long after a drop makes a folder it opens: one frame for its icon to appear, then a beat, as on iOS. */
internal const val FOLDER_OPEN_AFTER_DROP_MS = 120L
