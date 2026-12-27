// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.suggestions

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/**
 * The voice key's icon with a small microphone at its lower right, shown until the first dictation:
 * the mark alone does not say that it is the key to talk to.
 *
 * One white picture, so that whatever tint the toolbar puts on its keys colours the mark and the
 * badge alike. A class of its own because the strip caches icon widths by drawable class.
 */
class MicBadgeDrawable private constructor(res: Resources, bitmap: Bitmap) : BitmapDrawable(res, bitmap) {
    companion object {
        fun of(res: Resources, icon: Drawable): Drawable {
            val dp = res.displayMetrics.density
            val iconWidth = icon.intrinsicWidth
            val iconHeight = icon.intrinsicHeight
            if (iconWidth <= 0 || iconHeight <= 0) return icon
            // the same margin on all sides, so the mark stays where it was
            val pad = (5 * dp).toInt()
            val bitmap = Bitmap.createBitmap(iconWidth + 2 * pad, iconHeight + 2 * pad, Bitmap.Config.ARGB_8888)
            bitmap.density = res.displayMetrics.densityDpi
            val canvas = Canvas(bitmap)

            val mark = icon.constantState?.newDrawable(res)?.mutate() ?: icon
            mark.setBounds(pad, pad, pad + iconWidth, pad + iconHeight)
            mark.draw(canvas)
            canvas.drawColor(Color.WHITE, PorterDuff.Mode.SRC_IN)

            val x = pad + iconWidth - 1 * dp
            val y = pad + iconHeight - 2 * dp
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            canvas.drawCircle(x, y, 7.5f * dp, paint)
            paint.xfermode = null
            paint.color = Color.WHITE
            // capsule, cradle, stem and foot
            canvas.drawRoundRect(RectF(x - 2.25f * dp, y - 6 * dp, x + 2.25f * dp, y + 1.5f * dp), 2.25f * dp, 2.25f * dp, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.4f * dp
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(RectF(x - 4.25f * dp, y - 4.5f * dp, x + 4.25f * dp, y + 3.5f * dp), 0f, 180f, false, paint)
            canvas.drawLine(x, y + 3.5f * dp, x, y + 5.5f * dp, paint)
            canvas.drawLine(x - 2.5f * dp, y + 5.5f * dp, x + 2.5f * dp, y + 5.5f * dp, paint)
            return MicBadgeDrawable(res, bitmap)
        }
    }
}
