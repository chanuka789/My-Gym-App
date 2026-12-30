package com.spotter.watch

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.min

/** One screen: a beating heart, the number, and one round button. */
class MainActivity : Activity() {
    private lateinit var face: Face
    override fun onCreate(b: Bundle?) { super.onCreate(b); window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); face = Face(this) { toggle() }; setContentView(face); if (HeartService.allowed(this)) start() else requestPermissions(HeartService.NEEDED, 1) }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { super.onRequestPermissionsResult(c, p, r); if (HeartService.allowed(this)) start() else { Heart.problem = "Please allow sensors and Bluetooth"; face.invalidate() } }
    override fun onResume() { super.onResume(); Heart.listener = { runOnUiThread { face.invalidate() } }; face.invalidate() }
    override fun onPause() { Heart.listener = null; super.onPause() }
    private fun start() { startForegroundService(Intent(this, HeartService::class.java)) }
    private fun toggle() { if (Heart.on) stopService(Intent(this, HeartService::class.java)) else if (HeartService.allowed(this)) start() else requestPermissions(HeartService.NEEDED, 1) }
}

private class Face(c: Context, private val tap: () -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG); private val heart = Path()
    init { isClickable = true; contentDescription = "Heart rate. Tap to start or stop." }
    override fun onDraw(g: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val s = min(w, h); val x = w / 2; g.drawColor(Color.BLACK); val live = Heart.on && Heart.bpm > 0 && System.currentTimeMillis() - Heart.at < 15_000; val t = if (live) (System.currentTimeMillis() % (60_000L / Heart.bpm)) / (60_000f / Heart.bpm) else 1f; val k = 1 + if (t < .12f) .16f * t / .12f else if (t < .32f) .16f * (1 - (t - .12f) / .2f) else 0f
        p.style = Paint.Style.FILL; p.color = if (live) 0xFFFF4B52.toInt() else 0xFF55555C.toInt(); val r = s * .085f * k; val y = h * .235f; heart.reset(); heart.moveTo(x, y + r * 1.15f); heart.cubicTo(x - r * 2.1f, y - r * .15f, x - r * .95f, y - r * 1.55f, x, y - r * .45f); heart.cubicTo(x + r * .95f, y - r * 1.55f, x + r * 2.1f, y - r * .15f, x, y + r * 1.15f); g.drawPath(heart, p)
        p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.typeface = Typeface.create("sans-serif", Typeface.BOLD); p.textSize = s * .27f; g.drawText(if (live) "${Heart.bpm}" else "–", x, h * .565f, p); p.typeface = Typeface.DEFAULT; p.textSize = s * .062f; p.color = 0xFFB9B9C0.toInt()
        g.drawText(if (Heart.problem.isNotEmpty()) Heart.problem else if (!Heart.on) "Not sharing" else if (Heart.phones > 0) "Live on your phone" else "Open Spotter, Live heart rate", x, h * .665f, p)
        p.color = if (Heart.on) 0xFF2A2A2E.toInt() else Color.WHITE; val bh = s * .15f; val bw = s * .42f; g.drawRoundRect(x - bw / 2, h * .74f, x + bw / 2, h * .74f + bh, bh / 2, bh / 2, p); p.color = if (Heart.on) Color.WHITE else Color.BLACK; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = s * .068f; g.drawText(if (Heart.on) "Stop" else "Start", x, h * .74f + bh * .65f, p); if (live) postInvalidateDelayed(40)
    }
    override fun onTouchEvent(e: MotionEvent): Boolean { if (e.action == MotionEvent.ACTION_UP && e.y > height * .70f) { performClick(); tap(); return true }; return super.onTouchEvent(e) }
    override fun performClick(): Boolean { super.performClick(); return true }
}
