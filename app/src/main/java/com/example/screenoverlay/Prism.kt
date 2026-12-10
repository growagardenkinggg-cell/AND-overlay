package com.example.screenoverlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.view.View
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// =====================================================================
//  Glass prism look
// =====================================================================

object PrismColors {
    val EDGE = intArrayOf(
        Color.argb(235, 34, 211, 238),
        Color.argb(235, 139, 92, 246),
        Color.argb(235, 244, 114, 182),
        Color.argb(235, 251, 191, 36),
        Color.argb(235, 34, 211, 238)
    )
}

/** Frosted glass panel with a rainbow prism edge, a top sheen and a light streak. */
class PrismDrawable(
    private val radius: Float,
    private val strokePx: Float,
    private val darkness: Int = 150
) : Drawable() {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val streak = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(20, 255, 255, 255) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val box = RectF()
    private val clip = Path()
    private val streakPath = Path()

    override fun onBoundsChange(b: Rect) {
        val inset = strokePx / 2f
        box.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val l = b.left.toFloat()
        val t = b.top.toFloat()

        fill.shader = LinearGradient(
            l, t, b.right.toFloat(), b.bottom.toFloat(),
            intArrayOf(
                Color.argb(darkness, 46, 32, 110),
                Color.argb(darkness, 16, 14, 34),
                Color.argb(darkness, 8, 44, 72)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        sheen.shader = LinearGradient(
            0f, t, 0f, t + h * 0.5f,
            Color.argb(60, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        edge.strokeWidth = strokePx
        edge.shader = SweepGradient(b.exactCenterX(), b.exactCenterY(), PrismColors.EDGE, null)

        streakPath.reset()
        streakPath.moveTo(l + w * 0.55f, t)
        streakPath.lineTo(l + w * 0.75f, t)
        streakPath.lineTo(l + w * 0.35f, b.bottom.toFloat())
        streakPath.lineTo(l + w * 0.15f, b.bottom.toFloat())
        streakPath.close()

        clip.reset()
        clip.addRoundRect(box, radius, radius, Path.Direction.CW)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRoundRect(box, radius, radius, fill)
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRect(box, sheen)
        canvas.drawPath(streakPath, streak)
        canvas.restore()
        canvas.drawRoundRect(box, radius, radius, edge)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Dark background with soft coloured light blobs behind the glass. */
class AuroraDrawable : Drawable() {

    private val base = Paint().apply { color = Color.rgb(8, 8, 18) }
    private val blob = Paint(Paint.ANTI_ALIAS_FLAG)
    private var w = 0f
    private var h = 0f

    override fun onBoundsChange(b: Rect) {
        w = b.width().toFloat()
        h = b.height().toFloat()
    }

    private fun blobAt(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        val clear = Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))
        blob.shader = RadialGradient(x, y, r, color, clear, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, blob)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRect(bounds, base)
        blobAt(canvas, w * 0.10f, h * 0.08f, w * 0.95f, Color.argb(125, 139, 92, 246))
        blobAt(canvas, w * 0.98f, h * 0.42f, w * 0.85f, Color.argb(100, 34, 211, 238))
        blobAt(canvas, w * 0.15f, h * 0.88f, w * 0.95f, Color.argb(95, 244, 114, 182))
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

// =====================================================================
//  Icons. Original symbols drawn in code (not the companies' own logos).
// =====================================================================

class IconView(context: Context, private var id: String) : View(context) {

    var busy: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val orb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(120, 255, 255, 255)
    }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val oval = RectF()

    fun setProvider(newId: String) {
        id = newId
        invalidate()
    }

    private fun colors(): IntArray = when (id) {
        "gemini" -> intArrayOf(Color.parseColor("#4F8CFF"), Color.parseColor("#A66BFF"))
        "openrouter" -> intArrayOf(Color.parseColor("#6C7CFF"), Color.parseColor("#2BD4D4"))
        "deepseek" -> intArrayOf(Color.parseColor("#3B6BFF"), Color.parseColor("#19C6E6"))
        "openai" -> intArrayOf(Color.parseColor("#14B88C"), Color.parseColor("#0B7F66"))
        "grok" -> intArrayOf(Color.parseColor("#2B2B3A"), Color.parseColor("#8E94B0"))
        "claude" -> intArrayOf(Color.parseColor("#F59E6B"), Color.parseColor("#E0507A"))
        "groq" -> intArrayOf(Color.parseColor("#FF7A3D"), Color.parseColor("#FF2E6E"))
        else -> intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#22D3EE"))
    }

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        if (s <= 0f) return
        val r = s / 2f
        val c = colors()

        orb.shader = LinearGradient(0f, 0f, s, s, c[0], c[1], Shader.TileMode.CLAMP)
        canvas.drawCircle(r, r, r - 1f, orb)

        shine.shader = RadialGradient(
            s * 0.3f, s * 0.22f, s * 0.7f,
            Color.argb(120, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(r, r, r - 1f, shine)

        val rimW = max(1f, s * 0.035f)
        rim.strokeWidth = rimW
        canvas.drawCircle(r, r, r - rimW / 2f - 0.5f, rim)

        ink.strokeWidth = max(1.6f, s * 0.07f)

        if (busy) {
            for (i in 0..2) canvas.drawCircle(s * (0.3f + 0.2f * i), s * 0.5f, s * 0.06f, solid)
            return
        }
        glyph(canvas, s)
    }

    private fun glyph(c: Canvas, s: Float) {
        when (id) {
            "gemini" -> {
                path.reset()
                path.moveTo(0.5f * s, 0.24f * s)
                path.lineTo(0.76f * s, 0.7f * s)
                path.lineTo(0.24f * s, 0.7f * s)
                path.close()
                c.drawPath(path, ink)
                c.drawLine(0.12f * s, 0.5f * s, 0.36f * s, 0.5f * s, ink)
                c.drawLine(0.64f * s, 0.46f * s, 0.88f * s, 0.38f * s, ink)
                c.drawLine(0.66f * s, 0.55f * s, 0.9f * s, 0.55f * s, ink)
                c.drawLine(0.64f * s, 0.63f * s, 0.88f * s, 0.72f * s, ink)
            }
            "openrouter" -> {
                val ax = 0.25f * s; val ay = 0.7f * s
                val bx = 0.5f * s; val by = 0.3f * s
                val cx = 0.75f * s; val cy = 0.7f * s
                c.drawLine(ax, ay, bx, by, ink)
                c.drawLine(bx, by, cx, cy, ink)
                c.drawLine(ax, ay, cx, cy, ink)
                c.drawCircle(ax, ay, 0.085f * s, solid)
                c.drawCircle(bx, by, 0.085f * s, solid)
                c.drawCircle(cx, cy, 0.085f * s, solid)
            }
            "deepseek" -> {
                for (k in 0..1) {
                    val dy = 0.2f * s * k
                    path.reset()
                    path.moveTo(0.2f * s, 0.4f * s + dy)
                    path.cubicTo(0.33f * s, 0.24f * s + dy, 0.45f * s, 0.56f * s + dy, 0.58f * s, 0.4f * s + dy)
                    path.cubicTo(0.66f * s, 0.31f * s + dy, 0.74f * s, 0.34f * s + dy, 0.8f * s, 0.4f * s + dy)
                    c.drawPath(path, ink)
                }
            }
            "openai" -> {
                path.reset()
                for (i in 0..5) {
                    val a = Math.toRadians(30.0 + 60.0 * i)
                    val x = (0.5f * s + 0.3f * s * cos(a)).toFloat()
                    val y = (0.5f * s + 0.3f * s * sin(a)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                c.drawPath(path, ink)
                c.drawCircle(0.5f * s, 0.5f * s, 0.06f * s, solid)
            }
            "grok" -> {
                c.save()
                c.rotate(-30f, 0.5f * s, 0.5f * s)
                oval.set(0.16f * s, 0.36f * s, 0.84f * s, 0.64f * s)
                c.drawOval(oval, ink)
                c.drawCircle(0.84f * s, 0.5f * s, 0.06f * s, solid)
                c.restore()
                c.drawCircle(0.5f * s, 0.5f * s, 0.07f * s, solid)
            }
            "claude" -> {
                oval.set(0.26f * s, 0.26f * s, 0.74f * s, 0.74f * s)
                c.drawArc(oval, 40f, 280f, false, ink)
                c.drawCircle(0.5f * s, 0.5f * s, 0.05f * s, solid)
            }
            "groq" -> {
                path.reset()
                path.moveTo(0.57f * s, 0.16f * s)
                path.lineTo(0.3f * s, 0.55f * s)
                path.lineTo(0.48f * s, 0.55f * s)
                path.lineTo(0.42f * s, 0.84f * s)
                path.lineTo(0.7f * s, 0.43f * s)
                path.lineTo(0.52f * s, 0.43f * s)
                path.close()
                c.drawPath(path, solid)
            }
            "orb" -> {
                path.reset()
                path.moveTo(0.5f * s, 0.16f * s)
                path.quadTo(0.54f * s, 0.46f * s, 0.84f * s, 0.5f * s)
                path.quadTo(0.54f * s, 0.54f * s, 0.5f * s, 0.84f * s)
                path.quadTo(0.46f * s, 0.54f * s, 0.16f * s, 0.5f * s)
                path.quadTo(0.46f * s, 0.46f * s, 0.5f * s, 0.16f * s)
                path.close()
                c.drawPath(path, solid)
            }
            else -> {
                c.drawLine(0.5f * s, 0.28f * s, 0.5f * s, 0.72f * s, ink)
                c.drawLine(0.28f * s, 0.5f * s, 0.72f * s, 0.5f * s, ink)
            }
        }
    }
}

// =====================================================================
//  Model lists (loaded live from each provider)
// =====================================================================

class ModelItem(val id: String, val label: String, val free: Boolean, val image: Boolean?)

object ModelCatalog {

    private fun get(url: String, headers: Map<String, String>): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).getJSONObject("error").getString("message")
                } catch (e: Exception) {
                    ""
                }
                throw Exception("error " + code + (if (msg.isNotEmpty()) ": " + msg else ""))
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    fun load(p: ProviderInfo, key: String, baseUrl: String): List<ModelItem> {
        val out = ArrayList<ModelItem>()
        when {
            p.id == "openrouter" -> {
                val data = JSONObject(get("https://openrouter.ai/api/v1/models", emptyMap())).getJSONArray("data")
                for (i in 0 until data.length()) {
                    val m = data.getJSONObject(i)
                    val id = m.optString("id")
                    if (id.isEmpty()) continue
                    val pricing = m.optJSONObject("pricing")
                    val free = id.endsWith(":free") ||
                        (pricing != null && pricing.optString("prompt") == "0" && pricing.optString("completion") == "0")
                    var image = false
                    val mods = m.optJSONObject("architecture")?.optJSONArray("input_modalities")
                    if (mods != null) {
                        for (j in 0 until mods.length()) if (mods.optString(j) == "image") image = true
                    }
                    out.add(ModelItem(id, m.optString("name", id), free, image))
                }
            }
            p.kind == "gemini" -> {
                if (key.isBlank()) throw Exception("Paste your key first, then choose a model.")
                val text = get(
                    "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200",
                    mapOf("x-goog-api-key" to key)
                )
                val arr = JSONObject(text).optJSONArray("models")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.getJSONObject(i)
                        val methods = m.optJSONArray("supportedGenerationMethods")
                        var ok = false
                        if (methods != null) {
                            for (j in 0 until methods.length()) if (methods.optString(j) == "generateContent") ok = true
                        }
                        if (!ok) continue
                        val id = m.optString("name").removePrefix("models/")
                        out.add(ModelItem(id, m.optString("displayName", id), false, if (id.startsWith("gemini")) true else null))
                    }
                }
            }
            p.kind == "claude" -> {
                if (key.isBlank()) throw Exception("Paste your key first, then choose a model.")
                val text = get(
                    "https://api.anthropic.com/v1/models?limit=100",
                    mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01")
                )
                val arr = JSONObject(text).optJSONArray("data")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.getJSONObject(i)
                        val id = m.optString("id")
                        out.add(ModelItem(id, m.optString("display_name", id), false, true))
                    }
                }
            }
            else -> {
                if (key.isBlank()) throw Exception("Paste your key first, then choose a model.")
                val chat = if (p.url.isNotBlank()) p.url else baseUrl
                if (chat.isBlank()) throw Exception("Enter the API address first.")
                val url = chat.replace("/chat/completions", "/models")
                val text = get(url, mapOf("Authorization" to "Bearer " + key))
                val arr = JSONObject(text).optJSONArray("data")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.getJSONObject(i).optString("id")
                        if (id.isNotEmpty()) out.add(ModelItem(id, id, false, null))
                    }
                }
            }
        }
        out.sortWith(compareBy<ModelItem>({ !it.free }, { it.label.lowercase() }))
        return out
    }
}
