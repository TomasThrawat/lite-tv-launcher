@file:JvmName("FocusRing")

package dev.lite.launcher

import android.view.View

// Focus ring placement and the dim backdrop shared by the modal overlays. UI thread only.

internal fun LauncherActivity.positionRing(cell: View) {
    val rv = ringView ?: return
    val r = root ?: return
    if (!cell.isAttachedToWindow || cell.width == 0) return
    cell.getLocationOnScreen(ringCellLoc)
    // The root doesn't move until a configuration change, which clears this flag.
    if (!rootLocCached) {
        r.getLocationOnScreen(ringRootLoc)
        rootLocCached = true
    }
    // getLocationOnScreen is post-transform, so scale the offsets to the visual centre.
    val sx = cell.scaleX
    val sy = cell.scaleY
    val cx = (ringCellLoc[0] - ringRootLoc[0]) + cell.width * sx / 2f
    val cy = (ringCellLoc[1] - ringRootLoc[1]) + cachedIcyOffset * sy
    // The ring scales with the cell so it keeps hugging the focused tile.
    rv.scaleX = sx
    rv.scaleY = sy
    rv.x = cx - ringLayoutW / 2f
    rv.y = cy - ringLayoutH / 2f
    if (rv.visibility != View.VISIBLE) rv.visibility = View.VISIBLE
}

/** Moves the ring over the drag target. Call after layout and scroll changes. */
internal fun LauncherActivity.updateRingAfterMove() {
    val s = shelf ?: return
    if (!s.reorderMode) return
    val cv = s.attached.get(s.dragIndex)
    if (cv != null && cv.isAttachedToWindow && cv.width > 0) positionRing(cv)
}

/** Shows the backdrop. No-op if already up, so the dim stays constant across overlays. */
internal fun LauncherActivity.ensureOverlayBackdropVisible() {
    val bd = overlayBackdrop ?: return
    if (bd.visibility == View.VISIBLE && bd.alpha >= 0.99f) return
    bd.animate().cancel()
    bd.visibility = View.VISIBLE
    bd.bringToFront()
    bd.animate().alpha(1f).setDuration(140).start()
}

/** Fades the backdrop out unless an overlay is open or queued to re-open. */
internal fun LauncherActivity.dismissOverlayBackdropIfIdle() {
    val bd = overlayBackdrop ?: return
    if (anyOverlayLogicallyOpen()) return
    bd.animate().cancel()
    bd.animate()
        .alpha(0f)
        .setDuration(140)
        .withEndAction {
            if (bd === overlayBackdrop && !anyOverlayLogicallyOpen()) bd.visibility = View.GONE
        }
        .start()
}

private fun LauncherActivity.anyOverlayLogicallyOpen(): Boolean =
    keymapOpenedFromSettings ||
        settingsOverlay?.visibility == View.VISIBLE ||
        keymapOverlay?.visibility == View.VISIBLE
