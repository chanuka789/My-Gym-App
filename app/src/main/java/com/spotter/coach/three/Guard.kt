package com.spotter.coach.three

import android.graphics.Bitmap
import android.graphics.Color
import android.view.TextureView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Looks at the real 3D picture on the screen. Graphics chips differ, and a mistake that no test phone shows can still happen on one phone:
 * a flash, or a picture in a wrong colour. The gym has no pink anywhere, and a camera never changes a part of the picture for one single moment,
 * so both can be recognised with a very small copy of the picture. Then [found] is called and the stage uses a simpler way of drawing.
 */
class Guard(private val found: (String) -> Unit) {
    private var count = 0; private var pink = 0; private var flash = 0; private var a = IntArray(0); private var b = IntArray(0); private var small: Bitmap? = null; private var tired = false; private var last = 0L
    fun restart() { count = 0; pink = 0; flash = 0; a = IntArray(0); b = IntArray(0) }

    /** Called for every new picture, on the main thread. Three pictures in a row are checked, often at the beginning and rarely later. */
    fun look(view: TextureView) {
        if (tired) return; val n = count++; val pause = if (n < 900) 36 else 360; if (n < 12 || n % pause > 2) { if (n % pause == 3) { a = IntArray(0); b = IntArray(0) }; return }
        val bmp = small ?: Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { small = it }
        val c = IntArray(W * H); if (runCatching { view.getBitmap(bmp); bmp.getPixels(c, 0, W, 0, 0, W, H) }.isFailure) { tired = true; return }
        val now = System.nanoTime(); if (now - last > 60_000_000L) { a = IntArray(0); b = IntArray(0) }; last = now // too far apart in time: then a difference can be real movement
        val r = check(a, b, c); if (r == PINK) pink++; if (r == FLASH) flash++; a = b; b = c
        if (pink >= 2 || flash >= 2) { val what = if (pink >= 2) "pink" else "flash"; restart(); found(what) }
    }

    companion object {
        const val W = 18; const val H = 18; const val FINE = 0; const val PINK = 1; const val FLASH = 2
        private fun pink(c: Int): Boolean { val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c); return min(r, b) > 110 && g < .62f * min(r, b) }
        private fun far(x: Int, y: Int) = max(max(abs(Color.red(x) - Color.red(y)), abs(Color.green(x) - Color.green(y))), abs(Color.blue(x) - Color.blue(y)))
        /** [a], [b] and [c] are three pictures in a row. The middle one flashed when a part of it is very different from both neighbours, while the neighbours are alike. */
        fun check(a: IntArray, b: IntArray, c: IntArray): Int {
            if (c.count(::pink) > c.size * .12f) return PINK; if (a.size != c.size || b.size != c.size) return FINE
            var odd = 0; for (i in c.indices) if (far(a[i], b[i]) > 70 && far(b[i], c[i]) > 70 && far(a[i], c[i]) < 30) odd++; return if (odd > c.size * .08f) FLASH else FINE
        }
    }
}
