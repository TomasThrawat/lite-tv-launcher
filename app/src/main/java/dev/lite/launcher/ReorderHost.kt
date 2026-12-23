package dev.lite.launcher

/**
 * The surface that currently owns the shared reorder context menu: either the
 * home shelf or the app drawer, never both.
 */
internal interface ReorderHost {

    /** Current menu cursor: MENU_HIDE / MENU_UNINSTALL / MENU_APP_INFO / MENU_MOVE. */
    fun menuSelection(): Int

    /** Hide the app from the shelf/drawer; it stays installed. */
    fun onMenuHide()

    fun onMenuUninstall()

    fun onMenuAppInfo()

    /** Confirm reorder. */
    fun onMenuMove()

    /** True when the app is a TV input, so Uninstall and App Info are suppressed. */
    fun menuAppIsInput(): Boolean
}
