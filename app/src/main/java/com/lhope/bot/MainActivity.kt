package com.lhope.bot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 32, 28, 32)
            setBackgroundColor(0xFF11151B.toInt())
        }
        val title = TextView(this).apply {
            text = "Lhope Bot"; textSize = 30f
            setTextColor(0xFFFFFFFF.toInt()); gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Navigateur flottant redimensionnable"; textSize = 15f
            setTextColor(0xFFB8C0CC.toInt()); gravity = Gravity.CENTER
            setPadding(0, 10, 0, 28)
        }
        val launch = Button(this).apply {
            text = "Ouvrir le navigateur flottant"
            setOnClickListener { openFloatingBrowser() }
        }
        val hint = TextView(this).apply {
            text = "Autorise l'affichage par-dessus les autres applications pour utiliser la fenêtre libre."
            textSize = 13f; setTextColor(0xFF8994A3.toInt()); gravity = Gravity.CENTER
            setPadding(0, 22, 0, 0)
        }
        fun matchWidth() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        root.addView(title, matchWidth()); root.addView(subtitle, matchWidth())
        root.addView(launch, matchWidth()); root.addView(hint, matchWidth())
        setContentView(root)
    }

    private fun openFloatingBrowser() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Autorise Lhope Bot à s'afficher par-dessus les autres applications.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        startService(Intent(this, FloatingBrowserService::class.java))
        finish()
    }
}
