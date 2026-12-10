package com.example.screenoverlay

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Settings screen: choose the AI provider, paste the key, pick a model, get free keys. */
class MainActivity : Activity() {

    private lateinit var statusCard: TextView
    private lateinit var keyField: EditText
    private lateinit var modelField: EditText
    private lateinit var urlField: EditText
    private lateinit var urlLabel: TextView
    private lateinit var visionChip: TextView
    private lateinit var hint: TextView
    private lateinit var intervalField: EditText
    private lateinit var thinkField: EditText
    private val chips = HashMap<String, LinearLayout>()

    private var current: String = "gemini"
    private var vision = true

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())

    // ---------------------------------------------------------------- small builders

    private fun label(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(Ui.MUTED)
        t.textSize = 11f
        t.letterSpacing = 0.08f
        t.setPadding(dp(4), dp(14), 0, dp(6))
        return t
    }

    private fun field(hintText: String, value: String): EditText {
        val e = EditText(this)
        e.hint = hintText
        e.setHintTextColor(Ui.MUTED)
        e.setTextColor(Ui.TEXT)
        e.setText(value)
        e.textSize = 15f
        e.setSingleLine(true)
        e.background = Ui.rounded(Color.parseColor("#22FFFFFF"), dp(16).toFloat(), Color.parseColor("#33FFFFFF"), dp(1))
        e.setPadding(dp(14), dp(13), dp(14), dp(13))
        return e
    }

    private fun button(text: String, filled: Boolean): TextView {
        val b = TextView(this)
        b.text = text
        b.setTextColor(Color.WHITE)
        b.textSize = 16f
        b.typeface = Typeface.DEFAULT_BOLD
        b.gravity = Gravity.CENTER
        b.setPadding(0, dp(14), 0, dp(14))
        b.background = if (filled) Ui.gradient(dp(24).toFloat()) else
            Ui.rounded(Color.parseColor("#26FFFFFF"), dp(24).toFloat(), Color.parseColor("#33FFFFFF"), dp(1))
        return b
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(dp(16), dp(14), dp(16), dp(16))
        c.background = PrismDrawable(dp(26).toFloat(), dp(2).toFloat(), 150)
        return c
    }

    private fun lp(top: Int = 0): LinearLayout.LayoutParams {
        val l = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        l.topMargin = dp(top)
        return l
    }

    private fun providerChip(p: ProviderInfo): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(6), dp(6), dp(14), dp(6))
        row.addView(IconView(this, p.id), LinearLayout.LayoutParams(dp(28), dp(28)))
        val t = TextView(this)
        t.text = p.label
        t.setTextColor(Ui.TEXT)
        t.textSize = 13f
        t.setPadding(dp(8), 0, 0, 0)
        row.addView(t)
        return row
    }

    private fun setProviderChipOn(row: LinearLayout, on: Boolean) {
        row.background = if (on) Ui.gradient(dp(22).toFloat()) else
            Ui.rounded(Color.parseColor("#22FFFFFF"), dp(22).toFloat(), Color.parseColor("#22FFFFFF"), dp(1))
    }

    // ---------------------------------------------------------------- screen

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#080812")
        window.navigationBarColor = Color.parseColor("#080812")

        current = Prefs.provider(this)

        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(16), dp(44), dp(16), dp(32))

        // header
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(IconView(this, "orb"), LinearLayout.LayoutParams(dp(46), dp(46)))
        val titleBox = LinearLayout(this)
        titleBox.orientation = LinearLayout.VERTICAL
        titleBox.setPadding(dp(12), 0, 0, 0)
        val title = TextView(this)
        title.text = "Screen AI"
        title.setTextColor(Ui.TEXT)
        title.textSize = 28f
        title.typeface = Typeface.DEFAULT_BOLD
        val sub = TextView(this)
        sub.text = "Ask about your screen. It points, draws and answers on top of any app."
        sub.setTextColor(Ui.MUTED)
        sub.textSize = 13f
        titleBox.addView(title)
        titleBox.addView(sub)
        head.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        page.addView(head)

        statusCard = TextView(this)
        statusCard.textSize = 14f
        statusCard.setTextColor(Ui.TEXT)
        statusCard.setPadding(dp(16), dp(14), dp(16), dp(14))
        statusCard.background = PrismDrawable(dp(22).toFloat(), 2f, 130)
        page.addView(statusCard, lp(16))

        // ---- provider card
        val provCard = card()
        provCard.addView(label("AI PROVIDER"))
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        for (p in Providers.all) {
            val c = providerChip(p)
            val l = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            l.rightMargin = dp(8)
            chipRow.addView(c, l)
            chips[p.id] = c
            c.setOnClickListener {
                saveCurrent()
                current = p.id
                Prefs.setProvider(this, current)
                loadProvider()
            }
        }
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(chipRow)
        provCard.addView(hs)

        hint = TextView(this)
        hint.setTextColor(Ui.MUTED)
        hint.textSize = 12f
        hint.setPadding(dp(4), dp(10), dp(4), 0)
        provCard.addView(hint)

        provCard.addView(label("API KEY"))
        keyField = field("", "")
        keyField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        provCard.addView(keyField)

        provCard.addView(label("MODEL  (empty = automatic)"))
        modelField = field("automatic", "")
        provCard.addView(modelField)

        val pick = button("Choose model  ▾", false)
        pick.textSize = 14f
        pick.setPadding(0, dp(11), 0, dp(11))
        provCard.addView(pick, lp(8))
        pick.setOnClickListener { openModelPicker() }

        urlLabel = label("API ADDRESS  (Custom only)")
        provCard.addView(urlLabel)
        urlField = field("https://.../v1/chat/completions", "")
        urlField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        provCard.addView(urlField)

        provCard.addView(label("SEND SCREENSHOT TO THE AI"))
        visionChip = Ui.chip(this, "")
        provCard.addView(
            visionChip,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        visionChip.setOnClickListener {
            vision = !vision
            refreshVisionChip()
        }

        provCard.addView(label("AUTO-SCAN EVERY (SECONDS, MIN 3; MIN 1 FOR CALIBRATED CHESS)"))
        intervalField = field("8", Prefs.interval(this).toString())
        intervalField.inputType = InputType.TYPE_CLASS_NUMBER
        provCard.addView(intervalField)

        provCard.addView(label("CHESS ENGINE THINK TIME (MS, 200-5000)"))
        thinkField = field("600", Prefs.thinkMs(this).toString())
        thinkField.inputType = InputType.TYPE_CLASS_NUMBER
        provCard.addView(thinkField)

        val save = button("Save", true)
        provCard.addView(save, lp(20))
        save.setOnClickListener {
            saveCurrent()
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            refreshStatus()
        }

        val access = button("Open Accessibility settings", false)
        provCard.addView(access, lp(10))
        access.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        page.addView(provCard, lp(14))

        // ---- free keys card
        val freeCard = card()
        freeCard.addView(label("GET A FREE KEY"))
        val freeNote = TextView(this)
        freeNote.text = "Official sign-up pages for services with a free tier. Limits can change, so check each page."
        freeNote.setTextColor(Ui.MUTED)
        freeNote.textSize = 12f
        freeNote.setPadding(dp(4), 0, dp(4), dp(8))
        freeCard.addView(freeNote)
        addFreeRow(freeCard, "gemini", "Google Gemini", "Free tier, reads screenshots. Sign in with Google.", "https://aistudio.google.com/apikey")
        addFreeRow(freeCard, "openrouter", "OpenRouter", "One key for hundreds of models. Names ending in :free cost nothing.", "https://openrouter.ai/keys")
        addFreeRow(freeCard, "groq", "Groq", "Free tier, very fast, text models.", "https://console.groq.com/keys")
        page.addView(freeCard, lp(14))

        // ---- guide card
        val guideCard = card()
        val guide = TextView(this)
        guide.text = "How to use\n" +
            "1. Pick a provider, paste its key, tap Save. Then switch on Screen Overlay in Accessibility (Downloaded apps).\n" +
            "2. A glowing orb appears. Drag it anywhere. Tap it to open the panel.\n" +
            "3. Type an instruction, for example: get from place 1 to 3. Tap Ask.\n" +
            "4. Boxes and arrows are drawn on the exact spots. Long-press the orb to clear them.\n" +
            "5. In the panel, tap the provider chip at the top to jump between providers that have a key saved.\n\n" +
            "Chips: Area = drag a region to scan only that part. Auto = re-scan when the screen changes. " +
            "Screen text = the answer appears as floating text with no panel. " +
            "Chess = shows Stockfish's best move as an arrow. FAST way: on a new game (starting position) tap Area, drag around the board, tap Calibrate. After that the board is read on the phone in a fraction of a second, with no AI, and you only tap Ask on your turn. Recalibrate if you change board theme or flip the board. Without calibration it falls back to the AI reading the screenshot (slower, needs a provider that sees screenshots).\n\n" +
            "Models that cannot see pictures only get the list of buttons and text on screen, so pointing works in " +
            "normal apps but not in games.\n\n" +
            "Privacy: the screen is sent to the chosen AI only when you tap Ask (or when Auto is on). " +
            "Your keys are stored only on this phone."
        guide.setTextColor(Ui.MUTED)
        guide.textSize = 13f
        guide.setLineSpacing(0f, 1.15f)
        guideCard.addView(guide)
        page.addView(guideCard, lp(14))

        val scroll = ScrollView(this)
        scroll.background = AuroraDrawable()
        scroll.isFillViewport = true
        scroll.addView(page)
        setContentView(scroll)

        loadProvider()
    }

    private fun addFreeRow(parent: LinearLayout, id: String, name: String, note: String, url: String) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(4), dp(8), dp(4), dp(8))
        row.addView(IconView(this, id), LinearLayout.LayoutParams(dp(36), dp(36)))
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(12), 0, dp(8), 0)
        val n = TextView(this)
        n.text = name
        n.setTextColor(Ui.TEXT)
        n.textSize = 15f
        n.typeface = Typeface.DEFAULT_BOLD
        val d = TextView(this)
        d.text = note
        d.setTextColor(Ui.MUTED)
        d.textSize = 12f
        box.addView(n)
        box.addView(d)
        row.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val open = Ui.chip(this, "Open")
        Ui.setChipOn(open, true)
        open.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: Exception) {
                Toast.makeText(this, url, Toast.LENGTH_LONG).show()
            }
        }
        row.addView(open)
        parent.addView(row)
    }

    override fun onResume() {
        super.onResume()
        if (::statusCard.isInitialized) refreshStatus()
    }

    // ---------------------------------------------------------------- saving and loading

    private fun saveCurrent() {
        Prefs.saveProvider(
            this, current,
            keyField.text.toString(),
            modelField.text.toString(),
            urlField.text.toString(),
            vision
        )
        val secs = intervalField.text.toString().trim().toIntOrNull() ?: 8
        Prefs.setInterval(this, secs.coerceAtLeast(1))
        val think = thinkField.text.toString().trim().toIntOrNull() ?: 600
        Prefs.setThinkMs(this, think.coerceIn(200, 5000))
    }

    private fun loadProvider() {
        val p = Providers.get(current)
        for ((id, c) in chips) setProviderChipOn(c, id == current)
        keyField.setText(Prefs.apiKey(this, current))
        keyField.hint = p.keyHint
        modelField.setText(Prefs.model(this, current))
        modelField.hint = if (p.defaultModel.isEmpty()) "model name" else p.defaultModel
        urlField.setText(Prefs.baseUrl(this))
        val custom = p.id == "custom"
        urlField.visibility = if (custom) View.VISIBLE else View.GONE
        urlLabel.visibility = urlField.visibility
        vision = Prefs.vision(this, current)
        refreshVisionChip()
        hint.text = when (p.id) {
            "gemini" -> "Free key from aistudio.google.com. Handles screenshots."
            "openrouter" -> "One key from openrouter.ai/keys works for every OpenRouter model. Tap Choose model to search them all."
            "groq" -> "Key from console.groq.com. Free tier, text only."
            "deepseek" -> "Key from platform.deepseek.com. Text only, no screenshots."
            "openai" -> "Key from platform.openai.com. Paid. Handles screenshots."
            "grok" -> "Key from console.x.ai. Paid. Use Choose model if the default is retired."
            "claude" -> "Key from console.anthropic.com. Paid. Handles screenshots."
            else -> "Any OpenAI-compatible service: paste its chat/completions address, key and model name."
        }
        refreshStatus()
    }

    private fun refreshVisionChip() {
        visionChip.text = if (vision) "Screenshot: ON" else "Screenshot: OFF (text only)"
        Ui.setChipOn(visionChip, vision)
    }

    private fun refreshStatus() {
        val enabled = isServiceEnabled()
        val active = Providers.get(Prefs.provider(this))
        val hasKey = Prefs.apiKey(this, active.id).isNotBlank()
        val sb = StringBuilder()
        sb.append(if (enabled) "✅  Overlay service is on" else "⚠  Overlay service is off. Turn it on in Accessibility.")
        sb.append('\n')
        sb.append(if (hasKey) "✅  Key saved for " + active.label else "⚠  No key saved yet for " + active.label)
        statusCard.text = sb.toString()
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains(packageName + "/")
    }

    // ---------------------------------------------------------------- model picker

    private fun openModelPicker() {
        val p = Providers.get(current)
        val dlg = Dialog(this, android.R.style.Theme_Material_NoActionBar)
        dlg.window?.setBackgroundDrawable(AuroraDrawable())

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(40), dp(16), dp(12))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(IconView(this, p.id), LinearLayout.LayoutParams(dp(34), dp(34)))
        val ttl = TextView(this)
        ttl.text = "Models  ·  " + p.label
        ttl.setTextColor(Ui.TEXT)
        ttl.textSize = 20f
        ttl.typeface = Typeface.DEFAULT_BOLD
        ttl.setPadding(dp(12), 0, 0, 0)
        top.addView(ttl, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = Ui.chip(this, "Close")
        close.setOnClickListener { dlg.dismiss() }
        top.addView(close)
        root.addView(top)

        val search = field("Search models", "")
        root.addView(search, lp(12))

        var onlyFree = false
        var onlyImage = false
        var items: List<ModelItem> = emptyList()
        val status = TextView(this)
        status.setTextColor(Ui.MUTED)
        status.textSize = 12f
        status.setPadding(dp(4), dp(8), dp(4), dp(6))
        status.text = "Loading models…"

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL

        fun render() {
            list.removeAllViews()
            val q = search.text.toString().trim().lowercase()
            val filtered = items.filter {
                (q.isEmpty() || it.id.lowercase().contains(q) || it.label.lowercase().contains(q)) &&
                    (!onlyFree || it.free) && (!onlyImage || it.image == true)
            }
            for (m in filtered.take(100)) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.VERTICAL
                row.setPadding(dp(14), dp(10), dp(14), dp(10))
                row.background = PrismDrawable(dp(16).toFloat(), 2f, 120)
                val name = TextView(this)
                name.text = m.label
                name.setTextColor(Ui.TEXT)
                name.textSize = 15f
                name.typeface = Typeface.DEFAULT_BOLD
                val idv = TextView(this)
                idv.text = m.id
                idv.setTextColor(Ui.MUTED)
                idv.textSize = 11f
                row.addView(name)
                row.addView(idv)
                val tags = StringBuilder()
                if (m.free) tags.append("FREE   ")
                if (m.image == true) tags.append("SEES IMAGES")
                if (tags.isNotEmpty()) {
                    val tg = TextView(this)
                    tg.text = tags.toString().trim()
                    tg.setTextColor(Ui.ACCENT2)
                    tg.textSize = 11f
                    tg.typeface = Typeface.DEFAULT_BOLD
                    tg.setPadding(0, dp(4), 0, 0)
                    row.addView(tg)
                }
                row.setOnClickListener {
                    modelField.setText(m.id)
                    val img = m.image
                    if (img != null) {
                        vision = img
                        refreshVisionChip()
                    }
                    dlg.dismiss()
                }
                list.addView(row, lp(8))
            }
            status.text = if (items.isEmpty()) status.text.toString()
            else "Showing " + minOf(100, filtered.size) + " of " + filtered.size + " models. Tap one to use it."
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { render() }
        })

        if (p.id == "openrouter") {
            val fr = LinearLayout(this)
            fr.orientation = LinearLayout.HORIZONTAL
            val freeChip = Ui.chip(this, "Free only")
            val imgChip = Ui.chip(this, "Sees images")
            val l1 = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            l1.rightMargin = dp(8)
            fr.addView(freeChip, l1)
            fr.addView(imgChip)
            freeChip.setOnClickListener {
                onlyFree = !onlyFree
                Ui.setChipOn(freeChip, onlyFree)
                render()
            }
            imgChip.setOnClickListener {
                onlyImage = !onlyImage
                Ui.setChipOn(imgChip, onlyImage)
                render()
            }
            root.addView(fr, lp(10))
        }

        root.addView(status)
        val sv = ScrollView(this)
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        dlg.setContentView(root)
        dlg.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dlg.show()

        val key = keyField.text.toString().trim()
        val url = urlField.text.toString().trim()
        Thread {
            try {
                val loaded = ModelCatalog.load(p, key, url)
                runOnUiThread {
                    if (dlg.isShowing) {
                        items = loaded
                        if (loaded.isEmpty()) status.text = "No models found." else render()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (dlg.isShowing) status.text = "Could not load models: " + (e.message ?: "unknown error")
                }
            }
        }.start()
    }
}
