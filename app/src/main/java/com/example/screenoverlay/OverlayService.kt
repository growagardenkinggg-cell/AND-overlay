package com.example.screenoverlay

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// =====================================================================
//  Settings storage (stays on the phone)
// =====================================================================
class ProviderInfo(
    val id: String,
    val label: String,
    val kind: String,          // "gemini", "claude" or "openai" (OpenAI-compatible)
    val url: String,
    val defaultModel: String,
    val vision: Boolean,
    val keyHint: String
)

object Providers {
    val all: List<ProviderInfo> = listOf(
        ProviderInfo("gemini", "Gemini (free)", "gemini", "", "gemini-flash-latest", true, "AIza... or AQ...."),
        ProviderInfo(
            "openrouter", "OpenRouter", "openai",
            "https://openrouter.ai/api/v1/chat/completions",
            "cognitivecomputations/dolphin-mistral-24b-venice-edition:free", false, "sk-or-..."
        ),
        ProviderInfo("groq", "Groq", "openai", "https://api.groq.com/openai/v1/chat/completions", "openai/gpt-oss-20b", false, "gsk_..."),
        ProviderInfo("deepseek", "DeepSeek", "openai", "https://api.deepseek.com/chat/completions", "deepseek-chat", false, "sk-..."),
        ProviderInfo("openai", "ChatGPT", "openai", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini", true, "sk-..."),
        ProviderInfo("grok", "Grok", "openai", "https://api.x.ai/v1/chat/completions", "grok-4", true, "xai-..."),
        ProviderInfo("claude", "Claude", "claude", "", "claude-sonnet-5-5", true, "sk-ant-..."),
        ProviderInfo("custom", "Custom", "openai", "", "", false, "your key")
    )

    fun get(id: String): ProviderInfo = all.firstOrNull { it.id == id } ?: all[0]
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    /** Old versions only had one key. Work out which provider it belonged to. */
    private fun legacyProvider(c: Context): String {
        val k = sp(c).getString("api_key", "") ?: ""
        return if (k.startsWith("sk-ant")) "claude" else "gemini"
    }

    fun provider(c: Context): String = sp(c).getString("provider", null) ?: legacyProvider(c)
    fun setProvider(c: Context, id: String) { sp(c).edit().putString("provider", id).apply() }

    fun apiKey(c: Context, p: String = provider(c)): String {
        val k = sp(c).getString("key_" + p, null)
        if (k != null) return k
        val legacy = sp(c).getString("api_key", "") ?: ""
        return if (legacy.isNotBlank() && legacyProvider(c) == p) legacy else ""
    }

    fun model(c: Context, p: String = provider(c)): String = sp(c).getString("model_" + p, "") ?: ""
    fun baseUrl(c: Context): String = sp(c).getString("url_custom", "") ?: ""
    fun vision(c: Context, p: String = provider(c)): Boolean =
        sp(c).getBoolean("vision_" + p, Providers.get(p).vision)

    fun interval(c: Context): Int = sp(c).getInt("interval", 8)
    fun thinkMs(c: Context): Int = sp(c).getInt("think_ms", 600)
    fun prompt(c: Context): String = sp(c).getString("prompt", "") ?: ""
    fun textMode(c: Context): Boolean = sp(c).getBoolean("text_mode", false)
    fun auto(c: Context): Boolean = sp(c).getBoolean("auto", false)

    fun saveProvider(c: Context, p: String, key: String, model: String, url: String, vision: Boolean) {
        sp(c).edit()
            .putString("key_" + p, key.trim())
            .putString("model_" + p, model.trim())
            .putString("url_custom", url.trim())
            .putBoolean("vision_" + p, vision)
            .apply()
    }

    fun setInterval(c: Context, v: Int) { sp(c).edit().putInt("interval", v).apply() }
    fun setThinkMs(c: Context, v: Int) { sp(c).edit().putInt("think_ms", v).apply() }
    fun setPrompt(c: Context, v: String) { sp(c).edit().putString("prompt", v).apply() }
    fun setTextMode(c: Context, v: Boolean) { sp(c).edit().putBoolean("text_mode", v).apply() }
    fun setAuto(c: Context, v: Boolean) { sp(c).edit().putBoolean("auto", v).apply() }
    fun chess(c: Context): Boolean = sp(c).getBoolean("chess", false)
    fun setChess(c: Context, v: Boolean) { sp(c).edit().putBoolean("chess", v).apply() }
}

// =====================================================================
//  Small UI helpers
// =====================================================================
object Ui {
    val ACCENT: Int = Color.parseColor("#8B5CF6")
    val ACCENT2: Int = Color.parseColor("#22D3EE")
    val BG: Int = Color.parseColor("#F0141420")
    val CARD: Int = Color.parseColor("#26FFFFFF")
    val TEXT: Int = Color.WHITE
    val MUTED: Int = Color.parseColor("#9CA3AF")

    fun dp(c: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics).toInt()

    fun rounded(color: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = radiusPx
        if (strokePx > 0) d.setStroke(strokePx, strokeColor)
        return d
    }

    fun gradient(radiusPx: Float): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(ACCENT, ACCENT2))
        d.cornerRadius = radiusPx
        return d
    }

    fun chip(c: Context, label: String): TextView {
        val t = TextView(c)
        t.text = label
        t.setTextColor(TEXT)
        t.textSize = 13f
        t.gravity = Gravity.CENTER
        t.setPadding(dp(c, 14f), dp(c, 8f), dp(c, 14f), dp(c, 8f))
        t.background = rounded(CARD, dp(c, 18f).toFloat())
        return t
    }

    fun setChipOn(chip: TextView, on: Boolean) {
        val r = dp(chip.context, 18f).toFloat()
        chip.background = if (on) gradient(r) else rounded(CARD, r)
    }
}

// =====================================================================
//  Drag-to-select area
// =====================================================================
class AreaSelectView(context: Context, private val onResult: (Rect?) -> Unit) : View(context) {

    private val d = context.resources.displayMetrics.density
    private val dim = Paint().apply { color = Color.argb(120, 0, 0, 0) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * d
        color = Ui.ACCENT2
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16f * d
        textAlign = Paint.Align.CENTER
    }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 139, 92, 246) }
    private val cancelRect = RectF()
    private val loc = IntArray(2)
    private var sx = 0f
    private var sy = 0f
    private var cx = 0f
    private var cy = 0f
    private var dragging = false
    private var done = false

    private fun finish(r: Rect?) {
        if (done) return
        done = true
        onResult(r)
    }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(loc)
        val w = width.toFloat()
        val h = height.toFloat()
        if (!dragging) {
            canvas.drawRect(0f, 0f, w, h, dim)
        } else {
            val l = min(sx, cx) - loc[0]
            val r = max(sx, cx) - loc[0]
            val t = min(sy, cy) - loc[1]
            val b = max(sy, cy) - loc[1]
            canvas.drawRect(0f, 0f, w, t, dim)
            canvas.drawRect(0f, b, w, h, dim)
            canvas.drawRect(0f, t, l, b, dim)
            canvas.drawRect(r, t, w, b, dim)
            canvas.drawRoundRect(RectF(l, t, r, b), 12f * d, 12f * d, border)
        }
        canvas.drawText("Drag over the area to scan", w / 2f, h * 0.2f, txt)
        cancelRect.set(w - 120f * d, 40f * d, w - 16f * d, 84f * d)
        canvas.drawRoundRect(cancelRect, 22f * d, 22f * d, pill)
        canvas.drawText("Cancel", cancelRect.centerX(), cancelRect.centerY() + 6f * d, txt)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (cancelRect.contains(e.x, e.y)) {
                    finish(null)
                    return true
                }
                sx = e.rawX; sy = e.rawY; cx = sx; cy = sy
                dragging = true
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                cx = e.rawX; cy = e.rawY
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                val r = Rect(
                    min(sx, cx).toInt(), min(sy, cy).toInt(),
                    max(sx, cx).toInt(), max(sy, cy).toInt()
                )
                if (r.width() < 40f * d || r.height() < 40f * d) finish(null) else finish(r)
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                finish(null)
            }
        }
        return true
    }
}

// =====================================================================
//  Overlay that draws boxes, arrows and floating text on the screen
// =====================================================================
class PointTarget(val rect: RectF, val label: String)

class MarksView(context: Context) : View(context) {

    private val dm = context.resources.displayMetrics
    private fun dp(v: Float): Float = v * dm.density

    private var targets: List<PointTarget> = emptyList()
    private var strokeLayout: StaticLayout? = null
    private var fillLayout: StaticLayout? = null
    private var textTop = 0f
    private var textW = 0
    private var pulse = 0f
    private val loc = IntArray(2)

    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val boxP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val numP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val labelP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.DEFAULT_BOLD
    }
    private val path = Path()

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 800
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
    }

    fun show(t: List<PointTarget>, text: String, textTopScreen: Float) {
        targets = t
        buildText(text, textTopScreen)
        if (t.isNotEmpty()) {
            if (!anim.isRunning) anim.start()
        } else {
            anim.cancel()
        }
        invalidate()
    }

    fun clear() = show(emptyList(), "", 0f)

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    private fun buildText(text: String, top: Float) {
        if (text.isBlank()) {
            strokeLayout = null
            fillLayout = null
            return
        }
        textW = (dm.widthPixels * 0.88f).toInt()
        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG)
        fill.color = Color.WHITE
        fill.textSize = dp(19f)
        fill.typeface = Typeface.DEFAULT_BOLD
        val stroke = TextPaint(Paint.ANTI_ALIAS_FLAG)
        stroke.color = Color.BLACK
        stroke.textSize = dp(19f)
        stroke.typeface = Typeface.DEFAULT_BOLD
        stroke.style = Paint.Style.STROKE
        stroke.strokeWidth = dp(5f)
        stroke.strokeJoin = Paint.Join.ROUND
        stroke.setShadowLayer(dp(6f), 0f, dp(2f), Color.argb(160, 0, 0, 0))
        val f = StaticLayout.Builder.obtain(text, 0, text.length, fill, textW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        val s = StaticLayout.Builder.obtain(text, 0, text.length, stroke, textW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        fillLayout = f
        strokeLayout = s
        val maxTop = max(dp(40f), dm.heightPixels - f.height - dp(40f))
        textTop = min(max(top, dp(40f)), maxTop)
    }

    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(loc)
        canvas.save()
        canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
        drawTargets(canvas)
        val s = strokeLayout
        val f = fillLayout
        if (s != null && f != null) {
            canvas.save()
            canvas.translate((dm.widthPixels - textW) / 2f, textTop)
            s.draw(canvas)
            f.draw(canvas)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun drawTargets(c: Canvas) {
        val n = targets.size
        if (n >= 2) {
            for (i in 0 until n - 1) arrowBetween(c, targets[i].rect, targets[i + 1].rect)
        } else if (n == 1) {
            bounceArrow(c, targets[0].rect)
        }
        for (i in 0 until n) box(c, targets[i], i + 1)
    }

    private fun box(c: Canvas, t: PointTarget, number: Int) {
        val grow = dp(5f) * pulse
        val r = RectF(t.rect)
        r.inset(-grow, -grow)
        val rad = dp(14f)

        glowP.color = Ui.ACCENT2
        glowP.strokeWidth = dp(10f)
        glowP.alpha = (50 + 70 * pulse).toInt()
        c.drawRoundRect(r, rad, rad, glowP)

        boxP.color = Ui.ACCENT2
        boxP.strokeWidth = dp(3f)
        c.drawRoundRect(r, rad, rad, boxP)

        // number badge
        fillP.color = Ui.ACCENT
        c.drawCircle(r.left, r.top, dp(14f), fillP)
        numP.textSize = dp(14f)
        c.drawText(number.toString(), r.left, r.top - (numP.descent() + numP.ascent()) / 2f, numP)

        // label pill
        if (t.label.isNotBlank()) {
            labelP.textSize = dp(13f)
            val tw = labelP.measureText(t.label)
            val padX = dp(10f)
            val ph = dp(26f)
            var py = r.bottom + dp(8f)
            if (py + ph > dm.heightPixels - dp(20f)) py = r.top - ph - dp(8f)
            val maxX = max(dp(8f), dm.widthPixels - tw - 2 * padX - dp(8f))
            val px = min(max(r.left, dp(8f)), maxX)
            fillP.color = Color.argb(215, 20, 20, 32)
            c.drawRoundRect(RectF(px, py, px + tw + 2 * padX, py + ph), ph / 2f, ph / 2f, fillP)
            c.drawText(t.label, px + padX, py + ph / 2f - (labelP.descent() + labelP.ascent()) / 2f, labelP)
        }
    }

    private fun edgePoint(rect: RectF, toward: PointF, pad: Float): PointF {
        val r = RectF(rect)
        r.inset(-pad, -pad)
        val cx = r.centerX()
        val cy = r.centerY()
        val dx = toward.x - cx
        val dy = toward.y - cy
        if (dx == 0f && dy == 0f) return PointF(cx, cy)
        val sx = if (dx != 0f) (r.width() / 2f) / abs(dx) else Float.MAX_VALUE
        val sy = if (dy != 0f) (r.height() / 2f) / abs(dy) else Float.MAX_VALUE
        val s = min(sx, sy)
        return PointF(cx + dx * s, cy + dy * s)
    }

    private fun arrowBetween(c: Canvas, a: RectF, b: RectF) {
        val ca = PointF(a.centerX(), a.centerY())
        val cb = PointF(b.centerX(), b.centerY())
        val start = edgePoint(a, cb, dp(8f))
        val end = edgePoint(b, ca, dp(12f))
        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = sqrt(dx * dx + dy * dy)
        if (len < dp(24f)) return
        val bend = len * 0.18f
        val ctrl = PointF(
            (start.x + end.x) / 2f + (-dy / len) * bend,
            (start.y + end.y) / 2f + (dx / len) * bend
        )
        drawCurve(c, start, ctrl, end)
    }

    private fun bounceArrow(c: Canvas, r: RectF) {
        val bounce = dp(10f) * pulse
        val cx = r.centerX()
        val above = r.top > dp(120f)
        val p0: PointF
        val p1: PointF
        if (above) {
            p0 = PointF(cx, r.top - dp(84f) + bounce)
            p1 = PointF(cx, r.top - dp(18f) + bounce)
        } else {
            p0 = PointF(cx, r.bottom + dp(84f) - bounce)
            p1 = PointF(cx, r.bottom + dp(18f) - bounce)
        }
        drawCurve(c, p0, PointF((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f), p1)
    }

    private fun drawCurve(c: Canvas, a: PointF, ctrl: PointF, b: PointF) {
        lineP.color = Ui.ACCENT2
        lineP.strokeWidth = dp(4f)
        lineP.alpha = (190 + 65 * pulse).toInt()
        path.reset()
        path.moveTo(a.x, a.y)
        path.quadTo(ctrl.x, ctrl.y, b.x, b.y)
        c.drawPath(path, lineP)

        val ang = atan2((b.y - ctrl.y).toDouble(), (b.x - ctrl.x).toDouble())
        val l = dp(20f).toDouble()
        val spread = Math.PI / 7
        val p2x = (b.x - l * cos(ang - spread)).toFloat()
        val p2y = (b.y - l * sin(ang - spread)).toFloat()
        val p3x = (b.x - l * cos(ang + spread)).toFloat()
        val p3y = (b.y - l * sin(ang + spread)).toFloat()
        path.reset()
        path.moveTo(b.x, b.y)
        path.lineTo(p2x, p2y)
        path.lineTo(p3x, p3y)
        path.close()
        fillP.color = Ui.ACCENT2
        c.drawPath(path, fillP)
    }
}

// =====================================================================
//  AI client (Claude Messages API)
// =====================================================================
object AiClient {

    class Step(
        val label: String,
        val node: Int?,
        val x: Float?,
        val y: Float?,
        val w: Float?,
        val h: Float?
    )

    class Result(val answer: String, val steps: List<Step>, val raw: String = "")

    private const val SYSTEM = """You are the brain of an Android screen-overlay assistant. The user sends an instruction together with a screenshot of their screen (or of a selected area) and a list of the UI elements that are on screen.
The screenshot has a faint yellow grid. The grid lines are labelled 100, 200 ... 900 along the top and left edges. All coordinates you return use this 0-1000 grid, where 0,0 is the top-left corner of the screenshot and 1000,1000 is the bottom-right corner.

Reply with ONLY a JSON object, no markdown, in exactly this shape:
{"answer": "short plain-text reply in the user's language", "steps": [{"label": "short label", "node": 12, "x": 500, "y": 400, "w": 120, "h": 80}]}

Rules:
- "answer" is what the user reads. Keep it short and useful. It may be empty if only pointing is needed.
- "steps" are places on the screen to point at, in the order the user should use them. Use an empty list when nothing needs pointing at.
- If a target matches an element from the list, set "node" to that element's id and leave x, y, w, h out. Its exact position will be used.
- Otherwise give x and y (the CENTER of the target) and, if you can, w and h (its size), all on the 0-1000 grid.
- Be precise: use the grid lines to measure positions.
- If no screenshot is available, rely on the element list and use node ids."""

    class ApiException(val code: Int, message: String) : Exception(message)

    private val RETRY_CODES = setOf(429, 500, 502, 503, 504, 529)

    fun ask(
        provider: ProviderInfo,
        apiKey: String,
        model: String,
        baseUrl: String,
        instruction: String,
        elements: String,
        cropNote: String,
        imageB64: String?,
        system: String = SYSTEM
    ): Result {
        val userText = "Instruction: " + instruction + "\n\n" + cropNote +
            "\n\nUI elements (id | label | action | center x,y on the 0-1000 grid):\n" + elements

        var current = if (model.isBlank()) provider.defaultModel else model
        // When the user left the model on automatic, switch to a lighter model if the main one is busy.
        val fallback = if (provider.id == "gemini" && model.isBlank()) "gemini-flash-lite-latest" else null

        var attempt = 0
        while (true) {
            try {
                return when (provider.kind) {
                    "claude" -> askClaude(apiKey, current, userText, imageB64, system)
                    "gemini" -> askGemini(apiKey, current, userText, imageB64, system)
                    else -> {
                        val url = if (provider.url.isNotBlank()) provider.url else baseUrl
                        if (url.isBlank()) throw Exception("Enter the API address for Custom in the app settings.")
                        if (current.isBlank()) throw Exception("Enter a model name in the app settings.")
                        askOpenAi(url, apiKey, current, userText, imageB64, system)
                    }
                }
            } catch (e: ApiException) {
                attempt++
                if (e.code !in RETRY_CODES || attempt >= 4) {
                    if (e.code == 503 || e.code == 529) {
                        throw Exception("The AI is busy right now (high demand). Tried " + attempt +
                            " times. Wait a minute, or choose another model or provider in the app settings.")
                    }
                    if (e.code == 429) {
                        throw Exception("Rate limit or free quota reached. Wait a minute, raise the auto-scan delay, or use another model.")
                    }
                    throw e
                }
                if (fallback != null && attempt == 2) current = fallback
                Thread.sleep(if (attempt == 1) 2000L else if (attempt == 2) 4000L else 8000L)
            }
        }
    }

    private fun askOpenAi(url: String, apiKey: String, model: String, userText: String, imageB64: String?, system: String): Result {
        val userContent: Any = if (imageB64 != null) {
            JSONArray()
                .put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + imageB64))
                )
                .put(JSONObject().put("type", "text").put("text", userText))
        } else {
            userText
        }
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", userContent))
            )

        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer " + apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiException(code, errorMessage(text, code))

            val resp = JSONObject(text)
            val choices = resp.optJSONArray("choices")
            if (choices == null || choices.length() == 0) throw Exception("The AI returned no answer.")
            val msg = choices.getJSONObject(0).optJSONObject("message")
            return parse(msg?.optString("content", "") ?: "")
        } finally {
            conn.disconnect()
        }
    }

    private fun askGemini(apiKey: String, model: String, userText: String, imageB64: String?, system: String): Result {
        val parts = JSONArray()
        if (imageB64 != null) {
            parts.put(
                JSONObject().put(
                    "inlineData", JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", imageB64)
                )
            )
        }
        parts.put(JSONObject().put("text", userText))

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
            )
            .put(
                "contents",
                JSONArray().put(JSONObject().put("role", "user").put("parts", parts))
            )
            .put(
                "generationConfig",
                JSONObject().put("maxOutputTokens", 4096).put("responseMimeType", "application/json")
            )

        val url = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent"
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-goog-api-key", apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiException(code, errorMessage(text, code))

            val resp = JSONObject(text)
            val cands = resp.optJSONArray("candidates")
            if (cands == null || cands.length() == 0) throw Exception("The AI returned no answer (it may have blocked the content).")
            val ps = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
            val sb = StringBuilder()
            if (ps != null) {
                for (i in 0 until ps.length()) sb.append(ps.getJSONObject(i).optString("text"))
            }
            return parse(sb.toString())
        } finally {
            conn.disconnect()
        }
    }

    private fun askClaude(apiKey: String, model: String, userText: String, imageB64: String?, system: String): Result {
        val content = JSONArray()
        if (imageB64 != null) {
            content.put(
                JSONObject()
                    .put("type", "image")
                    .put(
                        "source", JSONObject()
                            .put("type", "base64")
                            .put("media_type", "image/jpeg")
                            .put("data", imageB64)
                    )
            )
        }
        content.put(JSONObject().put("type", "text").put("text", userText))

        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 1024)
            .put("system", system)
            .put(
                "messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", content)
                )
            )

        val conn = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("x-api-key", apiKey)
            conn.setRequestProperty("anthropic-version", "2023-06-01")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw ApiException(code, errorMessage(text, code))

            val resp = JSONObject(text)
            val blocks = resp.getJSONArray("content")
            val sb = StringBuilder()
            for (i in 0 until blocks.length()) {
                val b = blocks.getJSONObject(i)
                if (b.optString("type") == "text") sb.append(b.optString("text"))
            }
            return parse(sb.toString())
        } finally {
            conn.disconnect()
        }
    }

    private fun errorMessage(text: String, code: Int): String {
        return try {
            "API error " + code + ": " + JSONObject(text).getJSONObject("error").getString("message")
        } catch (e: Exception) {
            "API error " + code
        }
    }

    private fun num(o: JSONObject, k: String): Float? {
        if (!o.has(k) || o.isNull(k)) return null
        val v = o.optDouble(k)
        return if (v.isNaN()) null else v.toFloat()
    }

    private fun parse(rawIn: String): Result {
        val raw = rawIn.replace(Regex("(?s)<think>.*?</think>"), "")
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) return Result(raw.trim(), emptyList(), raw)
        return try {
            val o = JSONObject(raw.substring(s, e + 1))
            val steps = ArrayList<Step>()
            val arr = o.optJSONArray("steps")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val st = arr.optJSONObject(i) ?: continue
                    val node = if (st.has("node") && !st.isNull("node")) st.optInt("node") else null
                    steps.add(
                        Step(
                            st.optString("label", ""), node,
                            num(st, "x"), num(st, "y"), num(st, "w"), num(st, "h")
                        )
                    )
                }
            }
            Result(o.optString("answer", ""), steps, raw.substring(s, e + 1))
        } catch (ex: Exception) {
            Result(raw.trim(), emptyList(), raw)
        }
    }
}

// =====================================================================
//  Chess: the AI reads the board, Stockfish finds the move
// =====================================================================

object Chess {

    const val SYSTEM = """You read chess positions from screenshots.
The screenshot has a faint yellow grid. The grid lines are labelled 100, 200 ... 900 along the top and left edges. All coordinates use this 0-1000 grid, where 0,0 is the top-left corner of the screenshot and 1000,1000 is the bottom-right corner.

Reply with ONLY a JSON object, no markdown, in exactly this shape:
{"fen": "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR", "white_at_bottom": true, "turn": "w", "board": {"x": 100, "y": 250, "w": 800, "h": 800}}

Rules:
- "fen" is the piece placement only: 8 ranks separated by "/", from rank 8 down to rank 1, files a to h. Uppercase letters are White pieces, lowercase are Black. Digits count empty squares. Always write it from White's point of view, even when the board is shown flipped.
- "white_at_bottom" is false when the board is flipped and Black's pieces are at the bottom.
- "turn" is the side to move: "w" or "b". Use the highlighted last move, move lists, clocks or whose turn is indicated. If unsure, choose the side whose pieces are at the bottom.
- "board" is the bounding box of the 8x8 squares only, without coordinate labels or frames, in the 0-1000 grid. x and y are the top-left corner.
- Look carefully at every square. Do not guess pieces that you cannot see."""

    class Move(val uci: String, val evalText: String)

    /** Rough sanity check so a misread board does not reach the engine. */
    fun validPlacement(p: String): Boolean {
        val ranks = p.split("/")
        if (ranks.size != 8) return false
        var wk = 0
        var bk = 0
        for (r in ranks) {
            var n = 0
            for (ch in r) {
                if (ch in '1'..'8') n += ch - '0'
                else if ("pnbrqkPNBRQK".indexOf(ch) >= 0) {
                    n += 1
                    if (ch == 'K') wk++
                    if (ch == 'k') bk++
                } else return false
            }
            if (n != 8) return false
        }
        return wk == 1 && bk == 1
    }

    private fun httpGet(url: String): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 45000
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return Pair(code, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            conn.disconnect()
        }
    }

    private fun fmt(pawns: Double): String = (if (pawns >= 0) "+" else "") + String.format(java.util.Locale.US, "%.2f", pawns)

    fun best(fen: String, depth: Int, ctx: android.content.Context? = null, thinkMs: Int = 600): Move {
        // 0) Stockfish built into the app: no internet, no waiting
        if (ctx != null) {
            val local = Engine.best(ctx, fen, thinkMs)
            if (local != null) return local
        }
        val enc = java.net.URLEncoder.encode(fen, "UTF-8")

        // 1) Stockfish web API
        try {
            val (code, text) = httpGet("https://stockfish.online/api/s/v2.php?fen=" + enc + "&depth=" + depth)
            if (code in 200..299) {
                val o = JSONObject(text)
                if (o.optBoolean("success", false)) {
                    val m = Regex("bestmove\\s+([a-h][1-8][a-h][1-8][qrbn]?)").find(o.optString("bestmove"))
                    if (m != null) {
                        val mate = if (o.isNull("mate")) null else o.optInt("mate")
                        val ev = if (mate != null && mate != 0) "mate in " + Math.abs(mate)
                        else fmt(o.optDouble("evaluation", 0.0))
                        return Move(m.groupValues[1], ev)
                    }
                }
            }
        } catch (e: Exception) {}

        // 2) Lichess cloud evaluation (Stockfish results for known positions)
        try {
            val (code, text) = httpGet("https://lichess.org/api/cloud-eval?fen=" + enc + "&multiPv=1")
            if (code in 200..299) {
                val pv = JSONObject(text).getJSONArray("pvs").getJSONObject(0)
                val first = pv.getString("moves").trim().split(" ")[0]
                val ev = if (pv.has("mate")) "mate in " + Math.abs(pv.getInt("mate"))
                else fmt(pv.optInt("cp", 0) / 100.0)
                return Move(first, ev)
            }
        } catch (e: Exception) {}

        throw Exception("The chess engine could not be reached. Check your internet and try again in a moment.")
    }
}

// =====================================================================
//  The accessibility service: bubble, panel, scanning, drawing
// =====================================================================
private class UiNode(val id: Int, val label: String, val clickable: Boolean, val bounds: Rect)

class OverlayService : AccessibilityService() {

    private lateinit var wm: WindowManager
    private val handler = Handler(Looper.getMainLooper())

    private var bubble: IconView? = null
    private var marks: MarksView? = null
    private var selector: AreaSelectView? = null

    private lateinit var panel: LinearLayout
    private lateinit var panelParams: WindowManager.LayoutParams
    private lateinit var input: EditText
    private lateinit var output: TextView
    private lateinit var outputScroll: ScrollView
    private lateinit var status: TextView
    private lateinit var headIcon: IconView
    private lateinit var providerChip: TextView
    private lateinit var chipChess: TextView
    private lateinit var chipCalib: TextView
    private lateinit var chipArea: TextView
    private lateinit var chipAuto: TextView
    private lateinit var chipMode: TextView

    private var panelShown = false
    private var area: Rect? = null
    private var busy = false
    private var lastSignature = 0

    private val autoRunnable = object : Runnable {
        override fun run() {
            autoTick()
            if (Prefs.auto(this@OverlayService)) {
                handler.postDelayed(this, autoDelayMs())
            }
        }
    }

    /** Calibrated chess reads on the phone, so it may scan every second; AI scans stay at 3 s or more. */
    private fun autoDelayMs(): Long {
        val floor = if (Prefs.chess(this) && ChessVision.load(this) != null) 1 else 3
        return Prefs.interval(this).coerceAtLeast(floor) * 1000L
    }

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())

    // ---------------------------------------------------------------- lifecycle

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        buildMarks()
        buildPanel()
        buildBubble()
        if (Prefs.auto(this)) startAuto()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { marks?.let { wm.removeView(it) } } catch (e: Exception) {}
        try { bubble?.let { wm.removeView(it) } } catch (e: Exception) {}
        try { selector?.let { wm.removeView(it) } } catch (e: Exception) {}
        hidePanel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- building the windows

    private fun buildMarks() {
        val v = MarksView(this)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        wm.addView(v, p)
        marks = v
    }

    private fun buildBubble() {
        val v = IconView(this, "orb")

        val p = WindowManager.LayoutParams(
            dp(56), dp(56),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        p.x = dp(10)
        p.y = dp(240)

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var downTime = 0L
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = p.x; startY = p.y
                    touchX = e.rawX; touchY = e.rawY
                    moved = false
                    downTime = e.eventTime
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - touchX
                    val dy = e.rawY - touchY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        p.x = startX + dx.toInt()
                        p.y = startY + dy.toInt()
                        wm.updateViewLayout(v, p)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (e.eventTime - downTime > 600) clearMarks() else togglePanel()
                    }
                    true
                }
                else -> false
            }
        }
        wm.addView(v, p)
        bubble = v
    }

    private fun buildPanel() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(14), dp(16), dp(16))
        root.background = PrismDrawable(dp(28).toFloat(), dp(2).toFloat(), 170)

        // header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        val title = TextView(this)
        title.text = "Screen AI"
        title.setTextColor(Ui.TEXT)
        title.textSize = 18f
        title.typeface = Typeface.DEFAULT_BOLD
        title.setPadding(dp(10), 0, 0, 0)
        headIcon = IconView(this, "orb")
        header.addView(headIcon, LinearLayout.LayoutParams(dp(30), dp(30)))
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        providerChip = Ui.chip(this, "")
        providerChip.setOnClickListener { cycleProvider() }
        header.addView(providerChip)
        val minimize = TextView(this)
        minimize.text = "—"
        minimize.setTextColor(Ui.MUTED)
        minimize.textSize = 22f
        minimize.setPadding(dp(14), 0, dp(4), 0)
        minimize.setOnClickListener { hidePanel() }
        header.addView(minimize)
        root.addView(header)

        // output
        output = TextView(this)
        output.setTextColor(Ui.TEXT)
        output.textSize = 15f
        output.setPadding(dp(4), dp(8), dp(4), dp(8))
        outputScroll = ScrollView(this)
        outputScroll.visibility = View.GONE
        outputScroll.addView(output)
        val osLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(140))
        osLp.topMargin = dp(8)
        root.addView(outputScroll, osLp)

        // input
        input = EditText(this)
        input.hint = "Ask anything, e.g. get from place 1 to 3"
        input.setHintTextColor(Ui.MUTED)
        input.setTextColor(Ui.TEXT)
        input.textSize = 15f
        input.background = Ui.rounded(Ui.CARD, dp(16).toFloat())
        input.setPadding(dp(14), dp(12), dp(14), dp(12))
        input.maxLines = 3
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        val inLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        inLp.topMargin = dp(10)
        root.addView(input, inLp)

        // chips
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        chipArea = Ui.chip(this, "Area")
        chipAuto = Ui.chip(this, "Auto")
        chipMode = Ui.chip(this, "Screen text")
        val chipClear = Ui.chip(this, "Clear")
        chipChess = Ui.chip(this, "Chess")
        chipCalib = Ui.chip(this, "Calibrate")
        val chips = listOf(chipArea, chipAuto, chipMode, chipChess, chipCalib, chipClear)
        for (ch in chips) {
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = dp(6)
            row.addView(ch, lp)
        }
        val rowLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        rowLp.topMargin = dp(10)
        val rowScroll = android.widget.HorizontalScrollView(this)
        rowScroll.isHorizontalScrollBarEnabled = false
        rowScroll.addView(row)
        root.addView(rowScroll, rowLp)

        chipArea.setOnClickListener {
            if (area != null) {
                area = null
                updateChips()
            } else {
                startAreaSelect()
            }
        }
        chipAuto.setOnClickListener {
            val on = !Prefs.auto(this)
            Prefs.setAuto(this, on)
            if (on) startAuto() else stopAuto()
            updateChips()
            setStatus(if (on) "Auto-scan on. It re-scans when the screen changes." else "Auto-scan off.")
        }
        chipMode.setOnClickListener {
            Prefs.setTextMode(this, !Prefs.textMode(this))
            updateChips()
        }
        chipCalib.setOnClickListener { calibrateChess() }
        chipChess.setOnClickListener {
            Prefs.setChess(this, !Prefs.chess(this))
            if (Prefs.chess(this)) Engine.warmUp(this)
            updateChips()
            setStatus(
                if (Prefs.chess(this)) "Chess mode on. Start a new game, tap Area and drag around the board, tap Calibrate once (fast, no AI), then tap Ask on your turn."
                else "Chess mode off."
            )
        }
        chipClear.setOnClickListener {
            clearMarks()
            outputScroll.visibility = View.GONE
        }

        // ask button
        val ask = TextView(this)
        ask.text = "Ask  ➤"
        ask.setTextColor(Color.WHITE)
        ask.textSize = 16f
        ask.typeface = Typeface.DEFAULT_BOLD
        ask.gravity = Gravity.CENTER
        ask.setPadding(0, dp(13), 0, dp(13))
        ask.background = Ui.gradient(dp(24).toFloat())
        ask.setOnClickListener { onAskClicked() }
        val askLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        askLp.topMargin = dp(12)
        root.addView(ask, askLp)

        status = TextView(this)
        status.setTextColor(Ui.MUTED)
        status.textSize = 12f
        status.setPadding(dp(4), dp(8), dp(4), 0)
        root.addView(status)

        panel = root
        panelParams = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(20),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        panelParams.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        panelParams.y = dp(12)
        panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                panelParams.flags = panelParams.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                panelParams.blurBehindRadius = 40
            } catch (e: Exception) {}
        }
    }

    // ---------------------------------------------------------------- panel helpers

    private fun showPanel() {
        if (panelShown) return
        try {
            wm.addView(panel, panelParams)
            panelShown = true
        } catch (e: Exception) {
            return
        }
        if (input.text.isNullOrEmpty()) input.setText(Prefs.prompt(this))
        refreshProvider()
        updateChips()
        panel.alpha = 0f
        panel.translationY = dp(30).toFloat()
        panel.animate().alpha(1f).translationY(0f).setDuration(180).start()
    }

    private fun hidePanel() {
        if (!panelShown) return
        try { wm.removeView(panel) } catch (e: Exception) {}
        panelShown = false
    }

    private fun refreshProvider() {
        val p = Providers.get(Prefs.provider(this))
        headIcon.setProvider(p.id)
        providerChip.text = p.label + "  \u21C5"
    }

    /** Tap the provider chip in the panel to jump to the next provider that has a key saved. */
    private fun cycleProvider() {
        val ready = Providers.all.filter { Prefs.apiKey(this, it.id).isNotBlank() }
        if (ready.size < 2) {
            setStatus("Save keys for more providers in the Screen Overlay app to switch between them here.")
            return
        }
        val cur = Prefs.provider(this)
        val i = ready.indexOfFirst { it.id == cur }
        val next = ready[(i + 1) % ready.size]
        Prefs.setProvider(this, next.id)
        refreshProvider()
        val m = Prefs.model(this, next.id)
        setStatus("Now using " + next.label + " (" + (if (m.isBlank()) next.defaultModel else m) + ")")
    }

    private fun togglePanel() {
        if (panelShown) hidePanel() else showPanel()
    }

    private fun updateChips() {
        chipArea.text = if (area != null) "Area ✓" else "Area"
        Ui.setChipOn(chipArea, area != null)
        Ui.setChipOn(chipAuto, Prefs.auto(this))
        Ui.setChipOn(chipMode, Prefs.textMode(this))
        Ui.setChipOn(chipChess, Prefs.chess(this))
        val calibrated = ChessVision.load(this) != null
        chipCalib.text = if (calibrated) "Calibrated \u2713" else "Calibrate"
        Ui.setChipOn(chipCalib, calibrated)
    }

    private fun setStatus(s: String) {
        status.text = s
    }

    private fun setBusy(b: Boolean) {
        busy = b
        bubble?.busy = b
    }

    private fun clearMarks() {
        marks?.clear()
    }

    // ---------------------------------------------------------------- area selection

    private fun startAreaSelect() {
        hidePanel()
        val sel = AreaSelectView(this) { rect ->
            selector?.let { s ->
                try { wm.removeView(s) } catch (e: Exception) {}
            }
            selector = null
            if (rect != null) area = rect
            showPanel()
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        p.gravity = Gravity.TOP or Gravity.START
        wm.addView(sel, p)
        selector = sel
    }

    // ---------------------------------------------------------------- asking

    private fun onAskClicked() {
        if (busy) return
        if (Prefs.apiKey(this).isBlank() && !(Prefs.chess(this) && ChessVision.load(this) != null)) {
            setStatus("Add your API key first: open the Screen Overlay app.")
            return
        }
        val instruction = input.text.toString().trim()
        if (instruction.isEmpty() && !Prefs.chess(this)) {
            setStatus("Type what you want first.")
            return
        }
        if (instruction.isNotEmpty()) Prefs.setPrompt(this, instruction)
        try {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(input.windowToken, 0)
        } catch (e: Exception) {}
        runScan(instruction, false)
    }

    private fun runScan(instruction: String, auto: Boolean) {
        if (busy) return
        setBusy(true)
        val showPanelAfter = panelShown && !Prefs.textMode(this) && !auto
        hidePanel()
        bubble?.visibility = View.INVISIBLE
        marks?.visibility = View.INVISIBLE

        handler.postDelayed({
            val sel = area
            val chessFast = Prefs.chess(this)
            val root = if (chessFast) null else findTargetRoot()
            val nodes: List<UiNode> = if (root != null) collectNodes(root, sel) else emptyList()
            capture { bmp ->
                bubble?.visibility = View.VISIBLE
                marks?.visibility = View.VISIBLE
                if (showPanelAfter) {
                    showPanel()
                    setStatus("Thinking…")
                }
                process(instruction, nodes, bmp, sel, auto)
            }
        }, if (Prefs.chess(this)) 130L else 350L)
    }

    private fun process(instruction: String, nodes: List<UiNode>, bmp: Bitmap?, sel: Rect?, auto: Boolean) {
        if (Prefs.chess(this)) {
            processChess(bmp, sel, auto)
            return
        }
        val size = screenSize()
        val imgRect = sel ?: Rect(0, 0, size.x, size.y)

        var b64: String? = null
        if (bmp != null && Prefs.vision(this)) {
            try {
                val cropped = if (sel != null) cropTo(bmp, sel, size) else bmp
                b64 = encode(prepare(cropped))
            } catch (e: Exception) {
                b64 = null
            }
        }
        val note = when {
            b64 == null -> "No screenshot is available. Rely on the element list and use node ids."
            sel != null -> "The screenshot is a crop of the region the user selected. Grid coordinates refer to this crop."
            else -> "The screenshot shows the full screen."
        }
        val elements = describe(nodes, imgRect)
        val provider = Providers.get(Prefs.provider(this))
        val key = Prefs.apiKey(this)
        val model = Prefs.model(this)
        val baseUrl = Prefs.baseUrl(this)

        Thread {
            try {
                val result = AiClient.ask(provider, key, model, baseUrl, instruction, elements, note, b64)
                handler.post { onResult(result, nodes, imgRect, sel) }
            } catch (e: Exception) {
                handler.post { onError(e) }
            }
        }.start()
    }

    private var lastChessHash = 0

    private var lastPlacement = ""

    private fun processChess(bmp: Bitmap?, sel: Rect?, auto: Boolean) {
        if (bmp == null) {
            onError(Exception("Screenshots need Android 11 or newer."))
            return
        }
        val calib = ChessVision.load(this)
        if (calib != null) {
            processChessLocal(bmp, sel, auto, calib)
            return
        }
        processChessAi(bmp, sel, auto)
    }

    /** Fast path: read the board on the phone (no AI), then ask Stockfish. */
    private fun processChessLocal(bmp: Bitmap, sel: Rect?, auto: Boolean, calib: ChessCalib) {
        val size = screenSize()
        val imgRect = sel ?: Rect(0, 0, size.x, size.y)
        val cropped = if (sel != null) cropTo(bmp, sel, size) else bmp
        val t0 = System.currentTimeMillis()
        Thread {
            try {
                val rd = ChessVision.read(cropped, calib)
                    ?: throw Exception("I could not find the board. Select the area around it, or tap Calibrate again.")
                if (!Chess.validPlacement(rd.placement)) {
                    throw Exception("I misread the board (" + rd.placement + "). Close the move list or hints over the board, or tap Calibrate again.")
                }
                if (auto && rd.placement == lastPlacement) {
                    handler.post { setBusy(false) }
                    return@Thread
                }
                lastPlacement = rd.placement
                val tRead = System.currentTimeMillis()
                val turn = if (calib.whiteBottom) "w" else "b"
                val mv = Chess.best(rd.placement + " " + turn + " - - 0 1", 12, this, Prefs.thinkMs(this))
                val tEng = System.currentTimeMillis()
                val timing = "Board read " + (tRead - t0) + " ms, engine " + (tEng - tRead) + " ms" +
                    (if (Engine.installed(this)) "" else " (web engine)")
                val sx = imgRect.width().toFloat() / cropped.width
                val sy = imgRect.height().toFloat() / cropped.height
                val bx = imgRect.left + rd.board.left * sx
                val by = imgRect.top + rd.board.top * sy
                val bw = rd.board.width() * sx
                val bh = rd.board.height() * sy
                handler.post { onChessResult(mv, rd.placement, turn, calib.whiteBottom, bx, by, bw, bh, sel, timing) }
            } catch (e: Exception) {
                handler.post { onError(e) }
            }
        }.start()
    }

    /** Slower path used before calibration: the AI reads the board. */
    private fun processChessAi(bmp: Bitmap, sel: Rect?, auto: Boolean) {
        val size = screenSize()
        val imgRect = sel ?: Rect(0, 0, size.x, size.y)
        if (!Prefs.vision(this)) {
            onError(Exception("Tap Calibrate on a starting position for instant offline reading, or use a provider that sees screenshots with Screenshot turned on."))
            return
        }
        val cropped = if (sel != null) cropTo(bmp, sel, size) else bmp
        if (auto) {
            val tiny = Bitmap.createScaledBitmap(cropped, 24, 24, true)
            val px = IntArray(24 * 24)
            tiny.getPixels(px, 0, 24, 0, 0, 24, 24)
            val h = px.contentHashCode()
            if (h == lastChessHash) {
                setBusy(false)
                return
            }
            lastChessHash = h
        }
        val b64 = encode(prepare(cropped))
        val provider = Providers.get(Prefs.provider(this))
        val key = Prefs.apiKey(this)
        val model = Prefs.model(this)
        val baseUrl = Prefs.baseUrl(this)

        Thread {
            try {
                val r = AiClient.ask(
                    provider, key, model, baseUrl,
                    "Read the chess board in this screenshot.", "(none)",
                    "The screenshot shows the area the user selected, or the full screen.",
                    b64, Chess.SYSTEM
                )
                val rawJson = r.raw.trim()
                val unreadable = "The AI did not return a readable board. Tap Calibrate for instant reading without AI, or pick a stronger model."
                if (!rawJson.startsWith("{")) throw Exception(unreadable)
                val j = try { JSONObject(rawJson) } catch (e: Exception) { throw Exception(unreadable) }
                val placement = j.optString("fen").trim()
                if (!Chess.validPlacement(placement)) {
                    throw Exception("I could not read a valid board. Select the area tightly around the board and try again.")
                }
                val turn = if (j.optString("turn", "w").lowercase().startsWith("b")) "b" else "w"
                val whiteBottom = j.optBoolean("white_at_bottom", true)
                val bo = j.optJSONObject("board") ?: throw Exception("I could not find the board on the screen.")
                val bx = imgRect.left + bo.optDouble("x", 0.0).toFloat() / 1000f * imgRect.width()
                val by = imgRect.top + bo.optDouble("y", 0.0).toFloat() / 1000f * imgRect.height()
                val bw = bo.optDouble("w", 1000.0).toFloat() / 1000f * imgRect.width()
                val bh = bo.optDouble("h", 1000.0).toFloat() / 1000f * imgRect.height()
                val mv = Chess.best(placement + " " + turn + " - - 0 1", 12, this, Prefs.thinkMs(this))
                handler.post { onChessResult(mv, placement, turn, whiteBottom, bx, by, bw, bh, sel) }
            } catch (e: Exception) {
                handler.post { onError(e) }
            }
        }.start()
    }

    /** Learns the pieces of the current board theme from a starting position. */
    private fun calibrateChess() {
        if (busy) return
        val sel = area
        if (sel == null) {
            setStatus("First tap Area and drag around the board while it shows the starting position, then tap Calibrate.")
            return
        }
        setBusy(true)
        setStatus("Calibrating\u2026")
        hidePanel()
        bubble?.visibility = View.INVISIBLE
        marks?.visibility = View.INVISIBLE
        handler.postDelayed({
            capture { bmp ->
                bubble?.visibility = View.VISIBLE
                marks?.visibility = View.VISIBLE
                showPanel()
                if (bmp == null) {
                    setBusy(false)
                    setStatus("Screenshots need Android 11 or newer.")
                } else {
                    val size = screenSize()
                    val cropped = cropTo(bmp, sel, size)
                    Thread {
                        try {
                            val cal = ChessVision.calibrate(cropped)
                            ChessVision.save(this, cal)
                            lastPlacement = ""
                            Engine.warmUp(this)
                            handler.post {
                                setBusy(false)
                                updateChips()
                                setStatus("Calibrated (" + (if (cal.whiteBottom) "you are White" else "you are Black") + "). Now tap Ask on your turn.")
                            }
                        } catch (e: Exception) {
                            handler.post {
                                setBusy(false)
                                setStatus("\u26A0 " + (e.message ?: "Calibration failed"))
                            }
                        }
                    }.start()
                }
            }
        }, 300)
    }

    private fun squareRect(sq: String, whiteBottom: Boolean, bx: Float, by: Float, bw: Float, bh: Float): RectF {
        val f = sq[0] - 'a'
        val rk = sq[1] - '1'
        val col = if (whiteBottom) f else 7 - f
        val row = if (whiteBottom) 7 - rk else rk
        val cw = bw / 8f
        val ch = bh / 8f
        return RectF(bx + col * cw, by + row * ch, bx + (col + 1) * cw, by + (row + 1) * ch)
    }

    private fun onChessResult(
        mv: Chess.Move, placement: String, turn: String, whiteBottom: Boolean,
        bx: Float, by: Float, bw: Float, bh: Float, sel: Rect?, timing: String = ""
    ) {
        setBusy(false)

        val from = mv.uci.substring(0, 2)
        val to = mv.uci.substring(2, 4)
        val targets = ArrayList<PointTarget>()
        targets.add(PointTarget(squareRect(from, whiteBottom, bx, by, bw, bh), from))
        targets.add(PointTarget(squareRect(to, whiteBottom, bx, by, bw, bh), to))

        val side = if (turn == "w") "White" else "Black"
        val promo = if (mv.uci.length > 4) "  (promote to " + mv.uci.substring(4).uppercase() + ")" else ""
        val text = side + " to move: " + from + " \u2192 " + to + promo + "\nEvaluation: " + mv.evalText

        val size = screenSize()
        val anchor = if (sel != null) sel.bottom + dp(10).toFloat() else size.y * 0.12f
        if (panelShown && !Prefs.textMode(this)) {
            output.text = text + (if (timing.isNotEmpty()) "\n" + timing else "") + "\n\nBoard read as: " + placement
            outputScroll.visibility = View.VISIBLE
            marks?.show(targets, "", 0f)
            setStatus("Done. If the arrow looks wrong, re-select the area tightly around the board.")
        } else {
            marks?.show(targets, text, anchor)
        }
    }

    private fun onResult(result: AiClient.Result, nodes: List<UiNode>, imgRect: Rect, sel: Rect?) {
        setBusy(false)
        val minSize = dp(40).toFloat()
        val targets = ArrayList<PointTarget>()
        for ((i, st) in result.steps.withIndex()) {
            var r: RectF? = null
            if (st.node != null) {
                val n = nodes.firstOrNull { it.id == st.node }
                if (n != null) r = RectF(n.bounds)
            }
            if (r == null && st.x != null && st.y != null) {
                val cx = imgRect.left + st.x / 1000f * imgRect.width()
                val cy = imgRect.top + st.y / 1000f * imgRect.height()
                val w = if (st.w != null && st.w > 0f) st.w / 1000f * imgRect.width() else dp(64).toFloat()
                val h = if (st.h != null && st.h > 0f) st.h / 1000f * imgRect.height() else dp(64).toFloat()
                r = RectF(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
            }
            if (r != null) {
                if (r.width() < minSize) r.inset(-(minSize - r.width()) / 2f, 0f)
                if (r.height() < minSize) r.inset(0f, -(minSize - r.height()) / 2f)
                val label = if (st.label.isNotBlank()) st.label else "Step " + (i + 1)
                targets.add(PointTarget(r, label))
            }
        }

        val size = screenSize()
        val anchor = if (sel != null) sel.bottom + dp(10).toFloat() else size.y * 0.12f

        if (panelShown && !Prefs.textMode(this)) {
            val sb = StringBuilder(result.answer)
            if (result.steps.isNotEmpty()) {
                if (sb.isNotEmpty()) sb.append("\n\n")
                for ((i, st) in result.steps.withIndex()) {
                    sb.append(i + 1).append(". ").append(st.label).append('\n')
                }
            }
            output.text = sb.toString().trim()
            outputScroll.visibility = View.VISIBLE
            marks?.show(targets, "", 0f)
            setStatus("Done.")
        } else {
            marks?.show(targets, result.answer, anchor)
            if (panelShown) setStatus("Done.")
        }
    }

    private fun onError(e: Exception) {
        setBusy(false)
        val msg = "⚠ " + (e.message ?: "Something went wrong")
        if (panelShown) {
            output.text = msg
            outputScroll.visibility = View.VISIBLE
            setStatus("")
        } else {
            marks?.show(emptyList(), msg, screenSize().y * 0.12f)
        }
    }

    // ---------------------------------------------------------------- auto scan

    private fun startAuto() {
        handler.removeCallbacks(autoRunnable)
        handler.postDelayed(autoRunnable, autoDelayMs())
    }

    private fun stopAuto() {
        handler.removeCallbacks(autoRunnable)
    }

    private fun autoTick() {
        if (!Prefs.auto(this) || busy || panelShown || selector != null) return
        val instruction = Prefs.prompt(this)
        if ((instruction.isBlank() && !Prefs.chess(this)) ||
            (Prefs.apiKey(this).isBlank() && !(Prefs.chess(this) && ChessVision.load(this) != null))) return
        if (!Prefs.chess(this)) {
            val root = findTargetRoot() ?: return
            val nodes = collectNodes(root, area)
            val sig = nodes.joinToString("|") { it.label }.hashCode()
            if (sig == lastSignature) return
            lastSignature = sig
        }
        runScan(instruction, true)
    }

    // ---------------------------------------------------------------- reading the screen

    private fun findTargetRoot(): AccessibilityNodeInfo? {
        val r = rootInActiveWindow
        if (r != null && r.packageName?.toString() != packageName) return r
        for (w in windows) {
            if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                val root = w.root
                if (root != null && root.packageName?.toString() != packageName) return root
            }
        }
        return null
    }

    private fun collectNodes(root: AccessibilityNodeInfo, area: Rect?): List<UiNode> {
        val out = ArrayList<UiNode>()
        walk(root, area, out, 0)
        return out
    }

    private fun walk(n: AccessibilityNodeInfo, area: Rect?, out: MutableList<UiNode>, depth: Int) {
        if (depth > 40 || out.size >= 120) return
        if (!n.isVisibleToUser) return
        val r = Rect()
        n.getBoundsInScreen(r)
        val raw = n.text ?: n.contentDescription
        val label = raw?.toString()?.trim() ?: ""
        val useful = n.isClickable || label.isNotEmpty()
        if (useful && !r.isEmpty && (area == null || Rect.intersects(area, r))) {
            out.add(UiNode(out.size + 1, label.take(60), n.isClickable, r))
        }
        for (i in 0 until n.childCount) {
            val ch = n.getChild(i) ?: continue
            walk(ch, area, out, depth + 1)
        }
    }

    private fun describe(nodes: List<UiNode>, img: Rect): String {
        if (nodes.isEmpty()) return "(none)"
        val sb = StringBuilder()
        for (n in nodes) {
            val cx = ((n.bounds.centerX() - img.left) * 1000f / max(1, img.width())).toInt()
            val cy = ((n.bounds.centerY() - img.top) * 1000f / max(1, img.height())).toInt()
            sb.append(n.id).append(" | ")
                .append(if (n.label.isEmpty()) "(no text)" else n.label).append(" | ")
                .append(if (n.clickable) "tap" else "-").append(" | ")
                .append(cx).append(',').append(cy).append('\n')
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- screenshots

    private fun capture(cb: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) {
            cb(null)
            return
        }
        var finished = false
        val done: (Bitmap?) -> Unit = { b ->
            if (!finished) {
                finished = true
                cb(b)
            }
        }
        try {
            takeScreenshot(
                0,
                Executor { r -> handler.post(r) },
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                        var out: Bitmap? = null
                        try {
                            val hb = result.hardwareBuffer
                            val hw = Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                            out = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            hw?.recycle()
                            hb.close()
                        } catch (e: Exception) {
                            out = null
                        }
                        done(out)
                    }

                    override fun onFailure(errorCode: Int) {
                        done(null)
                    }
                }
            )
        } catch (e: Exception) {
            done(null)
        }
    }

    @Suppress("DEPRECATION")
    private fun screenSize(): Point {
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val p = Point()
            wm.defaultDisplay.getRealSize(p)
            p
        }
    }

    private fun cropTo(bmp: Bitmap, sel: Rect, size: Point): Bitmap {
        val sx = bmp.width.toFloat() / max(1, size.x)
        val sy = bmp.height.toFloat() / max(1, size.y)
        val l = (sel.left * sx).toInt().coerceIn(0, bmp.width - 2)
        val t = (sel.top * sy).toInt().coerceIn(0, bmp.height - 2)
        val w = (sel.width() * sx).toInt().coerceIn(1, bmp.width - l)
        val h = (sel.height() * sy).toInt().coerceIn(1, bmp.height - t)
        return Bitmap.createBitmap(bmp, l, t, w, h)
    }

    /** Scales the picture down and draws the faint 0-1000 grid the AI measures with. */
    private fun prepare(src: Bitmap): Bitmap {
        val maxSide = 1280f
        val scale = min(1f, maxSide / max(src.width, src.height))
        val w = max(1, (src.width * scale).toInt())
        val h = max(1, (src.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        val bmp = scaled.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(bmp)
        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        line.color = Color.argb(110, 255, 220, 0)
        line.strokeWidth = max(1f, w / 700f)
        val text = Paint(Paint.ANTI_ALIAS_FLAG)
        text.color = Color.rgb(255, 230, 60)
        text.textSize = max(14f, w / 40f)
        text.setShadowLayer(3f, 0f, 0f, Color.BLACK)
        for (i in 1..9) {
            val x = w * i / 10f
            val y = h * i / 10f
            c.drawLine(x, 0f, x, h.toFloat(), line)
            c.drawLine(0f, y, w.toFloat(), y, line)
            c.drawText((i * 100).toString(), x + 3f, text.textSize + 2f, text)
            c.drawText((i * 100).toString(), 3f, y - 3f, text)
        }
        return bmp
    }

    private fun encode(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
