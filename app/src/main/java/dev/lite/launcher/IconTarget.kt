package dev.lite.launcher

import android.graphics.Bitmap

/**
 * A view that can receive an asynchronously-decoded launcher icon. Implemented
 * by both the home-shelf cells and the app-drawer cells.
 */
internal interface IconTarget {

    /** Deliver a freshly decoded icon. Called on the UI thread. */
    fun setIconBitmap(bmp: Bitmap?)

    /** Package currently bound to this cell, or null once it is recycled. */
    fun iconTargetPackage(): String?

    /** True when the cell is on screen; recycled cells must not be invalidated. */
    fun iconTargetVisible(): Boolean
}
