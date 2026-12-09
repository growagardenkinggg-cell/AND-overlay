package com.example.screenoverlay

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Settings screen: API key, model, auto-scan interval, and the switch-on guide. */
class MainActivity : Activity() {

    private fun dp(v: Int): Int = Ui.dp(this, v.toFloat())

    private fun label(text: String): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(Ui.MUTED)
        t.textSize = 12f
        t.setPadding(dp(4), dp(16), 0, dp(6))
        return t
    }

    private fun field(hint: String, value: String): EditText {
        val e = EditText(this)
        e.hint = hint
        e.setHintTextColor(Ui.MUTED)
        e.setTextColor(Ui.TEXT)
        e.setText(value)
        e.textSize = 15f
        e.setSingleLine(true)
        e.background = Ui.rounded(Ui.CARD, dp(16).toFloat())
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
        b.background = if (filled) Ui.gradient(dp(24).toFloat()) else Ui.rounded(Ui.CARD, dp(24).toFloat())
        return b
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#0B0B14")
        window.navigationBarColor = Color.parseColor("#0B0B14")

        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setPadding(dp(20), dp(48), dp(20), dp(32))

        val title = TextView(this)
        title.text = "✦  Screen AI"
        title.setTextColor(Ui.TEXT)
        title.textSize = 30f
        title.typeface = Typeface.DEFAULT_BOLD
        page.addView(title)

        val sub = TextView(this)
        sub.text = "Ask about anything on your screen. It points, draws and answers on top of any app."
        sub.setTextColor(Ui.MUTED)
        sub.textSize = 14f
        sub.setPadding(dp(2), dp(6), 0, dp(8))
        page.addView(sub)

        val statusCard = TextView(this)
        statusCard.textSize = 14f
        statusCard.setTextColor(Ui.TEXT)
        statusCard.setPadding(dp(16), dp(14), dp(16), dp(14))
        statusCard.background = Ui.rounded(Ui.CARD, dp(18).toFloat())
        val scLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        scLp.topMargin = dp(8)
        page.addView(statusCard, scLp)
        statusCard.tag = "status"

        page.addView(label("API KEY  (free: Google Gemini key, starts with AIza  |  or Anthropic sk-ant-)"))
        val keyField = field("AIza... or sk-ant-...", Prefs.apiKey(this))
        keyField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        page.addView(keyField)

        page.addView(label("MODEL  (leave empty = automatic)"))
        val modelField = field("automatic", Prefs.model(this))
        page.addView(modelField)

        page.addView(label("AUTO-SCAN EVERY (SECONDS, MIN 3)"))
        val intervalField = field("8", Prefs.interval(this).toString())
        intervalField.inputType = InputType.TYPE_CLASS_NUMBER
        page.addView(intervalField)

        val save = button("Save", true)
        val saveLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        saveLp.topMargin = dp(22)
        page.addView(save, saveLp)
        save.setOnClickListener {
            val secs = intervalField.text.toString().trim().toIntOrNull() ?: 8
            val model = modelField.text.toString().trim()
            Prefs.saveSettings(this, keyField.text.toString(), model, secs.coerceAtLeast(3))
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
            refreshStatus(statusCard)
        }

        val access = button("Open Accessibility settings", false)
        val accLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        accLp.topMargin = dp(10)
        page.addView(access, accLp)
        access.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        val guide = TextView(this)
        guide.text = "How to use\n" +
            "1. Save your key, then switch on Screen Overlay in Accessibility (Downloaded apps).\n" +
            "2. A glowing ✦ bubble appears. Drag it anywhere. Tap it to open the panel.\n" +
            "3. Type an instruction, for example: get from place 1 to 3. Tap Ask.\n" +
            "4. Boxes and arrows are drawn on the exact spots. Long-press the bubble to clear them.\n\n" +
            "Chips: Area = drag a region to scan only that part. Auto = re-scan when the screen changes. " +
            "Screen text = the answer appears as floating text with no panel.\n\n" +
            "Privacy: the screen is sent to the AI only when you tap Ask (or when Auto is on). " +
            "Your key is stored only on this phone."
        guide.setTextColor(Ui.MUTED)
        guide.textSize = 13f
        guide.setLineSpacing(0f, 1.15f)
        guide.setPadding(dp(4), dp(22), dp(4), 0)
        page.addView(guide)

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.parseColor("#0B0B14"))
        scroll.isFillViewport = true
        scroll.addView(page)
        setContentView(scroll)
        statusCardRef = statusCard
        refreshStatus(statusCard)
    }

    private var statusCardRef: TextView? = null

    override fun onResume() {
        super.onResume()
        statusCardRef?.let { refreshStatus(it) }
    }

    private fun refreshStatus(card: TextView) {
        val enabled = isServiceEnabled()
        val hasKey = Prefs.apiKey(this).isNotBlank()
        val sb = StringBuilder()
        sb.append(if (enabled) "✅  Overlay service is on" else "⚠  Overlay service is off. Turn it on in Accessibility.")
        sb.append('\n')
        sb.append(if (hasKey) "✅  API key saved" else "⚠  No API key yet")
        card.text = sb.toString()
        card.visibility = View.VISIBLE
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.contains(packageName + "/")
    }
}
