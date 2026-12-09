package com.example.screenoverlay

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView

/**
 * Accessibility service that
 *  1. reads all visible text from the active window (screen reading), and
 *  2. shows a result in a draggable floating box (overlay).
 *
 * It uses TYPE_ACCESSIBILITY_OVERLAY, so no "Display over other apps"
 * permission is needed. Enabling the service is the only setup step.
 */
class OverlayService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var box: TextView? = null

    private val handler = Handler(Looper.getMainLooper())
    private var refreshQueued = false

    override fun onServiceConnected() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        addOverlay()
        scheduleRefresh()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Ignore our own overlay to avoid feedback loops.
        if (event?.packageName == packageName) return
        scheduleRefresh()
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        box?.let { runCatching { windowManager.removeView(it) } }
        box = null
        super.onDestroy()
    }

    // ---------------------------------------------------------------- overlay

    private fun addOverlay() {
        val view = TextView(this).apply {
            setBackgroundColor(Color.argb(200, 0, 0, 0))
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(24, 16, 24, 16)
            maxLines = 8
            text = "Overlay ready"
        }

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 200
        }

        // Drag to move.
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x; startY = params.y
                    touchX = e.rawX; touchY = e.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (e.rawX - touchX).toInt()
                    params.y = startY + (e.rawY - touchY).toInt()
                    windowManager.updateViewLayout(view, params)
                    true
                }
                else -> false
            }
        }

        windowManager.addView(view, params)
        box = view
    }

    // ----------------------------------------------------------- screen reading

    /** Throttle: at most one refresh every 500 ms. */
    private fun scheduleRefresh() {
        if (refreshQueued) return
        refreshQueued = true
        handler.postDelayed({
            refreshQueued = false
            refresh()
        }, 500)
    }

    private fun refresh() {
        val root = rootInActiveWindow ?: return
        val lines = mutableListOf<String>()
        collectText(root, lines, 0)
        if (Build.VERSION.SDK_INT < 33) root.recycle()

        box?.text = onScreenText(lines)
    }

    private fun collectText(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 40) return
        val t = node.text?.toString()?.trim()
        if (!t.isNullOrEmpty()) out.add(t)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, out, depth + 1)
            if (Build.VERSION.SDK_INT < 33) child.recycle()
        }
    }

    // ------------------------------------------------------------ YOUR LOGIC

    /**
     * Called with every piece of text currently visible on screen.
     * Return what the overlay should display. Replace this with your own
     * logic: search for keywords, count things, translate, and so on.
     */
    private fun onScreenText(lines: List<String>): String {
        val words = lines.sumOf { it.split(Regex("\\s+")).size }
        val preview = lines.take(3).joinToString("\n")
        return "${lines.size} text items, $words words\n$preview"
    }
}
