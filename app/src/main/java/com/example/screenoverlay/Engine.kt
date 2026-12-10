package com.example.screenoverlay

import android.content.Context
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * Stockfish running on the phone itself (built by the GitHub workflow into libstockfish*.so).
 * The process is started once and kept alive, so every move only costs the thinking time.
 */
object Engine {
    private var proc: Process? = null
    private var out: BufferedWriter? = null
    private var inp: BufferedReader? = null
    @Volatile private var failed = false

    private fun hasDotprod(): Boolean = try {
        File("/proc/cpuinfo").readText().contains("asimddp")
    } catch (e: Exception) {
        false
    }

    private fun binary(c: Context): File? {
        val dir = File(c.applicationInfo.nativeLibraryDir)
        val names = if (hasDotprod()) listOf("libstockfish_dp.so", "libstockfish.so") else listOf("libstockfish.so")
        for (n in names) {
            val f = File(dir, n)
            if (f.exists()) return f
        }
        return null
    }

    fun installed(c: Context): Boolean = binary(c) != null

    private fun send(s: String) {
        val w = out ?: return
        w.write(s)
        w.write("\n")
        w.flush()
    }

    private fun readLine(deadline: Long): String? {
        val r = inp ?: return null
        while (System.currentTimeMillis() < deadline) {
            if (r.ready()) return r.readLine()
            Thread.sleep(2)
        }
        return null
    }

    private fun waitFor(token: String, ms: Long): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (true) {
            val line = readLine(deadline) ?: return false
            if (line.startsWith(token)) return true
        }
    }

    @Synchronized
    private fun stop() {
        try { out?.write("quit\n"); out?.flush() } catch (e: Exception) {}
        try { proc?.destroy() } catch (e: Exception) {}
        proc = null
        out = null
        inp = null
    }

    @Synchronized
    private fun start(c: Context): Boolean {
        if (proc?.isAlive == true) return true
        stop()
        val bin = binary(c) ?: return false
        return try {
            val p = ProcessBuilder(bin.absolutePath).redirectErrorStream(true).start()
            proc = p
            out = BufferedWriter(OutputStreamWriter(p.outputStream))
            inp = BufferedReader(InputStreamReader(p.inputStream))
            send("uci")
            if (!waitFor("uciok", 10000)) {
                stop()
                false
            } else {
                val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
                send("setoption name Threads value " + threads)
                send("setoption name Hash value 64")
                send("isready")
                if (waitFor("readyok", 10000)) {
                    true
                } else {
                    stop()
                    false
                }
            }
        } catch (e: Exception) {
            stop()
            false
        }
    }

    /** Starts the engine in the background so the first move is not slowed down. */
    fun warmUp(c: Context) {
        if (failed) return
        val app = c.applicationContext
        Thread { if (!start(app)) failed = true }.start()
    }

    /** Best move for [fen], or null when the built-in engine is not available. */
    @Synchronized
    fun best(c: Context, fen: String, moveMs: Int): Chess.Move? {
        if (failed) return null
        if (!start(c.applicationContext)) {
            failed = true
            return null
        }
        try {
            send("position fen " + fen)
            send("go movetime " + moveMs)
            val deadline = System.currentTimeMillis() + moveMs + 5000L
            val white = fen.split(" ").getOrNull(1) != "b"
            var cp: Int? = null
            var mate: Int? = null
            while (true) {
                val line = readLine(deadline)
                if (line == null) {
                    stop()
                    return null
                }
                if (line.startsWith("info ") && line.contains(" score ") && !line.contains("bound")) {
                    val parts = line.split(" ")
                    val i = parts.indexOf("score")
                    if (i >= 0 && i + 2 < parts.size) {
                        val v = parts[i + 2].toIntOrNull()
                        if (parts[i + 1] == "cp") { cp = v; mate = null }
                        if (parts[i + 1] == "mate") { mate = v; cp = null }
                    }
                } else if (line.startsWith("bestmove")) {
                    val mv = line.split(" ").getOrNull(1) ?: ""
                    if (mv.length < 4 || mv == "(none)" || mv == "0000") {
                        throw Exception("There is no legal move here. The game may already be over.")
                    }
                    val m = mate
                    val ev = if (m != null) {
                        if (m > 0) "mate in " + m else "mated in " + (-m)
                    } else {
                        val pawns = (cp ?: 0) / 100.0 * (if (white) 1 else -1)
                        (if (pawns >= 0) "+" else "") + String.format(java.util.Locale.US, "%.2f", pawns)
                    }
                    return Chess.Move(mv, ev)
                }
            }
        } catch (e: java.io.IOException) {
            stop()
            return null
        }
    }
}
