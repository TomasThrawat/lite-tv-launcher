package dev.lite.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Bundle

/**
 * Hardware TV inputs (HDMI, AV, ...) as launcher entries via the TV Input
 * Framework. No special permission; devices without inputs get an empty list.
 */
internal object TvInputs {

    /** Passthrough inputs only. Never null; safe off the main thread. */
    @JvmStatic
    fun enumerate(ctx: Context?): MutableList<AppInfo> {
        val out = ArrayList<AppInfo>()
        if (ctx == null) return out
        try {
            val tim = ctx.getSystemService(Context.TV_INPUT_SERVICE) as TvInputManager?
                ?: return out
            val inputs: List<TvInputInfo?> = tim.tvInputList ?: return out
            for (info in inputs) {
                if (info == null || !info.isPassthroughInput) continue
                // Respect OEM-hidden inputs.
                try {
                    if (info.isHidden(ctx)) continue
                } catch (ignored: Throwable) {
                    // keep
                }
                val id: String? = info.id
                if (id.isNullOrEmpty()) continue
                out.add(AppInfo.tvInput(id, label(ctx, info)))
            }
        } catch (ignored: Throwable) {
            out.clear()
        }
        return out
    }

    /** OEM custom label, then input label, then a type-derived fallback. */
    private fun label(ctx: Context, info: TvInputInfo): String {
        try {
            val custom = info.loadCustomLabel(ctx)
            if (!custom.isNullOrEmpty()) return custom.toString()
        } catch (ignored: Throwable) {
            // fall through
        }
        try {
            val lbl = info.loadLabel(ctx)
            if (!lbl.isNullOrEmpty()) return lbl.toString()
        } catch (ignored: Throwable) {
            // fall through
        }
        return when (info.type) {
            TvInputInfo.TYPE_HDMI -> "HDMI"
            TvInputInfo.TYPE_COMPONENT -> "Component"
            TvInputInfo.TYPE_COMPOSITE -> "AV"
            TvInputInfo.TYPE_SVIDEO -> "S-Video"
            TvInputInfo.TYPE_SCART -> "SCART"
            TvInputInfo.TYPE_VGA -> "VGA"
            TvInputInfo.TYPE_DVI -> "DVI"
            TvInputInfo.TYPE_DISPLAY_PORT -> "DisplayPort"
            TvInputInfo.TYPE_TUNER -> "Tuner"
            else -> "Input"
        }
    }

    /** Returns false if no app on the device can switch inputs. */
    @JvmStatic
    fun launch(host: Activity?, inputId: String?, anim: Bundle?): Boolean {
        if (host == null || inputId.isNullOrEmpty()) return false
        return try {
            val uri = TvContract.buildChannelUriForPassthroughInput(inputId)
            val i = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(host.packageManager) == null) {
                false
            } else {
                host.startActivity(i, anim)
                true
            }
        } catch (ignored: Exception) {
            false
        }
    }
}
