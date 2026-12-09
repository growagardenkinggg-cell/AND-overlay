package com.example.screenoverlay

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** One screen: explains the setup and opens Accessibility settings. */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }

        val info = TextView(this).apply {
            text = "1. Tap the button below.\n" +
                "2. Open \"Installed apps\" (or \"Downloaded apps\").\n" +
                "3. Choose \"Screen Overlay\" and switch it on.\n\n" +
                "A floating box then shows the text currently on your screen. " +
                "Drag it anywhere."
            textSize = 16f
            setTextColor(Color.BLACK)
        }

        val button = Button(this).apply {
            text = "Open Accessibility settings"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        layout.addView(info)
        layout.addView(button)
        setContentView(layout)
    }
}
