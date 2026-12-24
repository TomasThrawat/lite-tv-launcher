@file:JvmName("InputDispatch")

package dev.lite.launcher

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View

/**
 * In reorder mode, a touch outside the context menu ends the mode.
 * Returns true when the event is consumed.
 */
internal fun LauncherActivity.handleTouchOutsideReorder(ev: MotionEvent): Boolean {
    if (ev.action != MotionEvent.ACTION_DOWN) return false
    val s = shelf
    val d = drawer
    val shelfReorder = s != null && s.reorderMode
    val drawerReorder = d != null && d.visibility == View.VISIBLE && d.reorderMode
    if (!shelfReorder && !drawerReorder) return false

    val menu = menuOverlay
    if (menu != null && menu.visibility == View.VISIBLE) {
        val w = if (menu.width != 0) menu.width else menu.measuredWidth
        val h = if (menu.height != 0) menu.height else menu.measuredHeight
        if (w > 0 && h > 0) {
            menu.getLocationOnScreen(menuOverlayLoc)
            val left = menuOverlayLoc[0]
            val top = menuOverlayLoc[1]
            if (ev.rawX >= left && ev.rawX <= left + w && ev.rawY >= top && ev.rawY <= top + h) return false
        }
    }
    if (shelfReorder) s.exitReorderMode(false) else d.exitReorderMode(false)
    return true
}

/** Overlay and shortcut keys. Null means the activity's default dispatch applies. */
internal fun LauncherActivity.handleLauncherKey(event: KeyEvent): Boolean? {
    if (keymapOverlay?.visibility == View.VISIBLE) {
        return if (handleKeymapOverlayKey(event)) true else null
    }
    if (settingsOverlay?.visibility == View.VISIBLE) {
        if (event.action == KeyEvent.ACTION_DOWN) {
            return if (handleSettingsKey(event.keyCode)) true else null
        }
        return if (isLetThroughKey(event.keyCode)) null else true
    }
    val code = event.keyCode
    if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0 ||
        keyMap.size() == 0 || isCoreNavKey(code)
    ) return null
    val pkg = keyMap.get(code) ?: return null
    val app = findAppByPackage(pkg)
    if (app != null) {
        launchApp(app, null)
        return true
    }
    // Stale binding: drop it and let the key through.
    keyMap.delete(code)
    saveKeyMap()
    return null
}

/** Keys a shortcut binding must never take over. */
private fun isCoreNavKey(kc: Int): Boolean = when (kc) {
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_ESCAPE,
    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
    KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_POWER -> true
    else -> false
}
