package com.example.screenoverlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.util.Base64
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What the app learned about one board theme: square colours, orientation and piece pictures. */
class ChessCalib(
    val light: Int,
    val dark: Int,
    val whiteBottom: Boolean,
    val labels: String,
    val data: List<FloatArray>
)

class BoardReading(val placement: String, val board: Rect)

/**
 * Reads a chess board straight from the screenshot, with no AI and no internet.
 * Calibrate once on the starting position, then every later position is read by
 * comparing each square with the pieces learned from that starting position.
 */
object ChessVision {

    private const val G = 20                 // each square becomes a 20 x 20 map
    private const val EMPTY_FRAC = 0.10f     // below this much ink the square is empty

    private class Px(val w: Int, val h: Int, val a: IntArray) {
        fun at(x: Int, y: Int): Int = a[min(max(y, 0), h - 1) * w + min(max(x, 0), w - 1)]
    }

    private fun px(b: Bitmap): Px {
        val a = IntArray(b.width * b.height)
        b.getPixels(a, 0, b.width, 0, 0, b.width, b.height)
        return Px(b.width, b.height, a)
    }

    private fun dist(p: Int, q: Int): Int =
        abs(Color.red(p) - Color.red(q)) + abs(Color.green(p) - Color.green(q)) + abs(Color.blue(p) - Color.blue(q))

    private fun lum(p: Int): Float =
        (0.299f * Color.red(p) + 0.587f * Color.green(p) + 0.114f * Color.blue(p)) / 255f

    private fun darkThr(c: ChessCalibColors): Float = c.darkLum * 0.5f
    private fun whiteThr(c: ChessCalibColors): Float = (c.lightLum + 1f) / 2f

    private class ChessCalibColors(light: Int, dark: Int) {
        val lightLum = lum(light)
        val darkLum = lum(dark)
    }

    // ------------------------------------------------------------------ finding things

    /** Finds the board by looking for the two square colours. */
    private fun findBoard(p: Px, light: Int, dark: Int): Rect? {
        val rows = IntArray(p.h)
        val cols = IntArray(p.w)
        var i = 0
        for (y in 0 until p.h) {
            for (x in 0 until p.w) {
                val c = p.a[i++]
                if (dist(c, light) < 36 || dist(c, dark) < 36) {
                    rows[y]++
                    cols[x]++
                }
            }
        }
        val maxR = rows.maxOrNull() ?: 0
        val maxC = cols.maxOrNull() ?: 0
        if (maxR < 120 || maxC < 120) return null
        var top = -1
        var bottom = -1
        var left = -1
        var right = -1
        for (y in 0 until p.h) if (rows[y] > maxR * 0.35f) {
            if (top < 0) top = y
            bottom = y
        }
        for (x in 0 until p.w) if (cols[x] > maxC * 0.35f) {
            if (left < 0) left = x
            right = x
        }
        if (top < 0 || left < 0) return null
        val r = Rect(left, top, right + 1, bottom + 1)
        if (r.width() < 160 || r.height() < 160) return null
        return r
    }

    /** The two most common colours in the middle band of the picture are the two square colours. */
    private fun squareColors(p: Px): IntArray? {
        val counts = HashMap<Int, IntArray>()   // bin -> [count, r, g, b]
        val y0 = (p.h * 0.38f).toInt()
        val y1 = (p.h * 0.62f).toInt()
        val x0 = (p.w * 0.15f).toInt()
        val x1 = (p.w * 0.85f).toInt()
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val c = p.a[y * p.w + x]
                val key = (Color.red(c) shr 4) * 256 + (Color.green(c) shr 4) * 16 + (Color.blue(c) shr 4)
                val e = counts.getOrPut(key) { IntArray(4) }
                e[0]++
                e[1] += Color.red(c)
                e[2] += Color.green(c)
                e[3] += Color.blue(c)
            }
        }
        val sorted = counts.values.sortedByDescending { it[0] }
        if (sorted.size < 2) return null
        val first = sorted[0]
        var second: IntArray? = null
        for (e in sorted) {
            if (e === first) continue
            val a = Color.rgb(first[1] / first[0], first[2] / first[0], first[3] / first[0])
            val b = Color.rgb(e[1] / e[0], e[2] / e[0], e[3] / e[0])
            if (dist(a, b) > 40) {
                second = e
                break
            }
        }
        if (second == null) return null
        val a = Color.rgb(first[1] / first[0], first[2] / first[0], first[3] / first[0])
        val b = Color.rgb(second[1] / second[0], second[2] / second[0], second[3] / second[0])
        return if (lum(a) >= lum(b)) intArrayOf(a, b) else intArrayOf(b, a)
    }

    // ------------------------------------------------------------------ one square

    private class Feat(val v: FloatArray, val ink: Float, val dark: Float)

    /** Two 20 x 20 maps per square: how dark and how white each little block is. */
    private fun feature(p: Px, x0: Float, y0: Float, cw: Float, ch: Float, col: ChessCalibColors): Feat {
        val dThr = darkThr(col)
        val wThr = whiteThr(col)
        val v = FloatArray(G * G * 2)
        var ink = 0f
        var darkSum = 0f
        for (j in 0 until G) {
            for (i in 0 until G) {
                var dark = 0
                var white = 0
                for (sj in 0..2) {
                    for (si in 0..2) {
                        val fx = 0.10f + 0.80f * (i + (si + 0.5f) / 3f) / G
                        val fy = 0.10f + 0.80f * (j + (sj + 0.5f) / 3f) / G
                        val l = lum(p.at((x0 + cw * fx).toInt(), (y0 + ch * fy).toInt()))
                        if (l < dThr) dark++ else if (l > wThr) white++
                    }
                }
                val dv = dark / 9f
                val wv = white / 9f
                v[(j * G + i) * 2] = dv
                v[(j * G + i) * 2 + 1] = wv
                ink += dv + wv
                darkSum += dv
            }
        }
        return Feat(v, ink / (G * G), darkSum / (G * G))
    }

    private fun l1(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += abs(a[i] - b[i])
        return s
    }

    // ------------------------------------------------------------------ layout helpers

    /** Screen square (row from the top, column from the left) to (file 0..7, rank 0..7). */
    private fun toFileRank(r: Int, c: Int, whiteBottom: Boolean): IntArray =
        if (whiteBottom) intArrayOf(c, 7 - r) else intArrayOf(7 - c, r)

    private fun startChar(file: Int, rank: Int): Char? = when (rank) {
        0 -> "RNBQKBNR"[file]
        1 -> 'P'
        6 -> 'p'
        7 -> "rnbqkbnr"[file]
        else -> null
    }

    // ------------------------------------------------------------------ calibrate

    /** [bmp] must show the starting position with the board roughly in the middle. */
    fun calibrate(bmp: Bitmap): ChessCalib {
        val p = px(bmp)
        val cols = squareColors(p) ?: throw Exception("I could not see the two board colours. Drag the area around the board and try again.")
        val light = cols[0]
        val dark = cols[1]
        val col = ChessCalibColors(light, dark)
        val board = findBoard(p, light, dark) ?: throw Exception("I could not find the board. Drag the area closer around it and try again.")
        val cw = board.width() / 8f
        val ch = board.height() / 8f

        val feats = Array(8) { r -> Array(8) { c -> feature(p, board.left + c * cw, board.top + r * ch, cw, ch, col) } }

        // the four middle rows must be empty and the outer rows full
        var midBusy = 0
        var outerFull = 0
        var maxMid = 0f
        for (r in 0..7) for (c in 0..7) {
            val ink = feats[r][c].ink
            if (r in 2..5) {
                if (ink > EMPTY_FRAC) midBusy++
                if (ink > maxMid) maxMid = ink
            } else if (ink > EMPTY_FRAC) {
                outerFull++
            }
        }
        if (midBusy > 0 || outerFull < 32) {
            throw Exception(
                "The board does not look like the starting position (found a board of " + board.width() + "x" + board.height() +
                    " px; pieces on the 32 start squares: " + outerFull + "/32; pieces in the empty middle: " + midBusy + "). " +
                    "Start a new game before any move and drag the area tightly around only the 8x8 squares."
            )
        }

        // black pieces have much more dark ink than white pieces
        var top = 0f
        var bottom = 0f
        for (c in 0..7) {
            top += feats[0][c].dark + feats[1][c].dark
            bottom += feats[6][c].dark + feats[7][c].dark
        }
        val whiteBottom = bottom < top

        val labels = StringBuilder()
        val data = ArrayList<FloatArray>()
        for (r in listOf(0, 1, 6, 7)) {
            for (c in 0..7) {
                val fr = toFileRank(r, c, whiteBottom)
                val ch0 = startChar(fr[0], fr[1]) ?: continue
                labels.append(ch0)
                data.add(feats[r][c].v)
            }
        }
        return ChessCalib(light, dark, whiteBottom, labels.toString(), data)
    }

    // ------------------------------------------------------------------ read

    fun read(bmp: Bitmap, calib: ChessCalib): BoardReading? {
        val p = px(bmp)
        val col = ChessCalibColors(calib.light, calib.dark)
        val board = findBoard(p, calib.light, calib.dark) ?: return null
        val cw = board.width() / 8f
        val ch = board.height() / 8f

        val grid = Array(8) { CharArray(8) { ' ' } }   // [rank 0..7][file 0..7]
        for (r in 0..7) {
            for (c in 0..7) {
                val f = feature(p, board.left + c * cw, board.top + r * ch, cw, ch, col)
                val fr = toFileRank(r, c, calib.whiteBottom)
                if (f.ink < EMPTY_FRAC) {
                    grid[fr[1]][fr[0]] = ' '
                } else {
                    var best = Float.MAX_VALUE
                    var label = ' '
                    for (k in calib.data.indices) {
                        val d = l1(f.v, calib.data[k])
                        if (d < best) {
                            best = d
                            label = calib.labels[k]
                        }
                    }
                    grid[fr[1]][fr[0]] = label
                }
            }
        }

        val sb = StringBuilder()
        for (rank in 7 downTo 0) {
            var empty = 0
            for (file in 0..7) {
                val ch2 = grid[rank][file]
                if (ch2 == ' ') {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(ch2)
                }
            }
            if (empty > 0) sb.append(empty)
            if (rank > 0) sb.append('/')
        }
        return BoardReading(sb.toString(), board)
    }

    // ------------------------------------------------------------------ storage

    private fun sp(c: Context) = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)

    fun save(c: Context, cal: ChessCalib) {
        val e = sp(c).edit()
        e.putInt("cc_light", cal.light)
        e.putInt("cc_dark", cal.dark)
        e.putBoolean("cc_wb", cal.whiteBottom)
        e.putString("cc_labels", cal.labels)
        for (i in cal.data.indices) {
            val f = cal.data[i]
            val bytes = ByteArray(f.size) { k -> (f[k] * 100f + 0.5f).toInt().coerceIn(0, 100).toByte() }
            e.putString("cc_t" + i, Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
        e.apply()
    }

    fun load(c: Context): ChessCalib? {
        val s = sp(c)
        val labels = s.getString("cc_labels", null) ?: return null
        if (labels.length != 32) return null
        val data = ArrayList<FloatArray>()
        for (i in 0 until labels.length) {
            val b64 = s.getString("cc_t" + i, null) ?: return null
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            data.add(FloatArray(bytes.size) { k -> bytes[k].toInt() / 100f })
        }
        return ChessCalib(s.getInt("cc_light", 0), s.getInt("cc_dark", 0), s.getBoolean("cc_wb", true), labels, data)
    }

    fun clear(c: Context) {
        sp(c).edit().remove("cc_labels").apply()
    }
}
