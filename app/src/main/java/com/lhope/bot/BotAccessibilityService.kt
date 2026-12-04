package com.lhope.bot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.View
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class BotAccessibilityService : AccessibilityService() {
    companion object {
        const val ACTION_START = "com.lhope.bot.START"
        const val ACTION_PAUSE = "com.lhope.bot.PAUSE"
        const val ACTION_RESUME = "com.lhope.bot.RESUME"
        const val ACTION_STOP = "com.lhope.bot.STOP"
        const val ACTION_RESTART = "com.lhope.bot.RESTART"
        const val ACTION_SCAN = "com.lhope.bot.SCAN"
        const val ACTION_SCAN_RESULT = "com.lhope.bot.SCAN_RESULT"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var scenario = BotScenario()
    private var currentIndex = 0
    private var running = false
    private var paused = false
    private var waitingForTrigger = false
    private var missingSince = 0L
    private var statusText = "En attente"
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private var statusView: TextView? = null
    private var receiverRegistered = false

    private val commandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_START -> startBot()
                ACTION_SCAN -> scanVisibleScreen()
                ACTION_PAUSE -> pauseBot("Pause manuelle")
                ACTION_RESUME -> resumeBot()
                ACTION_STOP -> stopBot("Arrêté")
                ACTION_RESTART -> restartBot()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val filter = IntentFilter().apply {
            addAction(ACTION_START); addAction(ACTION_PAUSE); addAction(ACTION_RESUME); addAction(ACTION_STOP); addAction(ACTION_RESTART); addAction(ACTION_SCAN)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(commandReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(commandReceiver, filter)
        receiverRegistered = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        updateStatus("Service prêt")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Les changements d'écran sont lus par le moteur au prochain cycle.
    }

    override fun onInterrupt() { pauseBot("Service interrompu") }


    private fun scanVisibleScreen() {
        val root = rootInActiveWindow
        if (root == null) {
            sendScanResult("AUCUN ÉCRAN ACCESSIBLE\n\nLe service Accessibilité ne peut pas lire l'écran actuel. Vérifie que LHope Bot est activé dans les paramètres Android, puis ouvre une page dans Quetta ou Chrome.")
            return
        }
        val report = StringBuilder()
        report.append("MÉTHODE : ACCESSIBILITÉ ANDROID\n")
        report.append("APPLICATION : ").append(root.packageName?.toString() ?: "inconnue").append("\n")
        report.append("ÉCRAN : ").append(root.className?.toString() ?: "inconnu").append("\n\n")
        val seen = LinkedHashSet<String>()
        var total = 0
        var textCount = 0
        var clickableCount = 0
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 40 || total >= 150) return
            total++
            val text = node.text?.toString()?.trim().orEmpty()
            val desc = node.contentDescription?.toString()?.trim().orEmpty()
            val clickable = node.isClickable || node.isFocusable
            if (text.isNotBlank() || desc.isNotBlank() || clickable) {
                val key = text + "|" + desc + "|" + node.className
                if (seen.add(key)) {
                    if (text.isNotBlank() || desc.isNotBlank()) textCount++
                    if (clickable) clickableCount++
                    report.append(if (clickable) "[ÉLÉMENT CLIQUABLE] " else "[ÉLÉMENT] ")
                    report.append(node.className?.toString()?.substringAfterLast('.') ?: "élément")
                    if (text.isNotBlank()) report.append("\n  Texte : ").append(text)
                    if (desc.isNotBlank()) report.append("\n  Description : ").append(desc)
                    report.append("\n")
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
            }
        }
        walk(root, 0)
        report.insert(0, "RÉSUMÉ : " + textCount + " éléments avec texte/description • " + clickableCount + " éléments cliquables\n\n")
        if (total >= 150) report.append("\n… Analyse limitée aux 150 premiers éléments pour garder le rapport léger.")
        report.append("\n\nLIMITES : cette lecture montre ce qu'Android expose à Accessibilité. Elle ne lit pas directement le code HTML ni les URL cachées des liens.")
        sendScanResult(report.toString())
    }

    private fun sendScanResult(report: String) {
        sendBroadcast(Intent(ACTION_SCAN_RESULT).setPackage(packageName).putExtra("report", report))
    }

    private fun startBot() {
        scenario = ScenarioStore.load(this)
        if (scenario.actions.isEmpty()) { updateStatus("Ajoute une action dans l'application"); return }
        currentIndex = 0; running = true; paused = false; waitingForTrigger = false; missingSince = 0L
        showOverlay()
        updateStatus("Bot actif • action 1/${scenario.actions.size}")
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun pauseBot(reason: String) {
        paused = true; running = false
        handler.removeCallbacks(tick)
        updateStatus("EN PAUSE • $reason")
        showOverlay()
    }


    private fun restartBot() {
        scenario = ScenarioStore.load(this)
        if (scenario.actions.isEmpty()) {
            stopBot("Aucun scénario à redémarrer")
            return
        }
        currentIndex = 0
        running = true
        paused = false
        waitingForTrigger = false
        missingSince = 0L
        showOverlay()
        updateStatus("Redémarrage • étape 1/${scenario.actions.size}")
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun resumeBot() {
        if (scenario.actions.isEmpty()) scenario = ScenarioStore.load(this)
        if (scenario.actions.isEmpty()) { updateStatus("Aucun scénario"); return }
        running = true; paused = false; missingSince = 0L
        updateStatus("Reprise • action ${currentIndex + 1}")
        handler.removeCallbacks(tick); handler.post(tick)
    }

    private fun stopBot(reason: String) {
        running = false; paused = false; waitingForTrigger = false
        handler.removeCallbacks(tick)
        updateStatus(reason)
        removeOverlay()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running || paused) return
            val pendingAction = scenario.actions.getOrNull(currentIndex)
            if (pendingAction?.actionType == "BACK") {
                if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                    missingSince = 0L
                    currentIndex++
                    updateStatus("Retour Android • ${pendingAction.title}")
                    handler.postDelayed(this, scenario.delayMs)
                } else {
                    pauseBot("Impossible d'effectuer le retour Android")
                }
                return
            }
            val root = rootInActiveWindow
            if (root == null) {
                handleNoMatch("Écran inaccessible")
                return
            }
            val activePackage = root.packageName?.toString().orEmpty()
            if (!activePackage.contains("chrome", ignoreCase = true) &&
                !activePackage.contains("quetta", ignoreCase = true)) {
                updateStatus("En attente de Chrome ou Quetta")
                handler.postDelayed(this, 700L)
                return
            }

            if (waitingForTrigger) {
                val trigger = findTextNode(root, scenario.restartTrigger)
                if (trigger != null) {
                    waitingForTrigger = false
                    currentIndex = 0
                    missingSince = 0L
                    updateStatus("Déclencheur détecté • nouvelle boucle")
                    handler.postDelayed(this, scenario.delayMs)
                } else {
                    updateStatus("En attente du déclencheur : ${scenario.restartTrigger}")
                    handler.postDelayed(this, 700L)
                }
                return
            }

            if (currentIndex !in scenario.actions.indices) {
                finishSequence()
                return
            }

            val action = scenario.actions[currentIndex]
            val primary = findTextNode(root, action.findText)
            if (primary != null) {
                val target = if (action.clickText.isBlank()) primary else findTextNode(root, action.clickText) ?: primary
                if (clickNode(target)) {
                    missingSince = 0L
                    val next = action.nextActionNumber.takeIf { it > 0 }?.minus(1) ?: (currentIndex + 1)
                    currentIndex = next
                    updateStatus("Cliqué • ${action.title}")
                    handler.postDelayed(this, scenario.delayMs)
                } else handleNoMatch("Texte trouvé mais non cliquable : ${action.findText}")
                return
            }

            val condition = action.conditions.firstOrNull { findTextNode(root, it.whenText) != null }
            if (condition != null) {
                val match = findTextNode(root, condition.whenText)
                val target = if (condition.clickText.isBlank()) match else findTextNode(root, condition.clickText) ?: match
                if (target != null && clickNode(target)) {
                    missingSince = 0L
                    currentIndex = condition.nextActionNumber.takeIf { it > 0 }?.minus(1) ?: (currentIndex + 1)
                    updateStatus("Condition détectée • ${condition.whenText}")
                    handler.postDelayed(this, scenario.delayMs)
                } else handleNoMatch("Condition trouvée mais clic impossible")
                return
            }

            handleNoMatch("Introuvable : ${action.findText} (et aucune condition)")
        }
    }

    private fun finishSequence() {
        if (scenario.loopEnabled && scenario.restartTrigger.isNotBlank()) {
            waitingForTrigger = true
            updateStatus("Séquence terminée • attente de « ${scenario.restartTrigger} »")
            handler.postDelayed(tick, 700L)
        } else {
            running = false
            updateStatus("Séquence terminée")
        }
    }

    private fun handleNoMatch(reason: String) {
        val now = System.currentTimeMillis()
        if (missingSince == 0L) missingSince = now
        val elapsed = now - missingSince
        if (elapsed >= scenario.searchTimeoutMs) {
            pauseBot(reason)
        } else {
            updateStatus("Recherche… ${reason} • ${((scenario.searchTimeoutMs - elapsed) / 1000L).coerceAtLeast(0)} s")
            handler.postDelayed(tick, 500L)
        }
    }

    private fun findTextNode(root: AccessibilityNodeInfo, wanted: String): AccessibilityNodeInfo? {
        if (wanted.isBlank()) return null
        val needle = wanted.trim().lowercase()
        fun walk(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
            if (depth > 35) return null
            val text = node.text?.toString().orEmpty().lowercase()
            val desc = node.contentDescription?.toString().orEmpty().lowercase()
            if (text.contains(needle) || desc.contains(needle)) return clickableAncestor(node) ?: node
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                val found = walk(child, depth + 1)
                if (found != null) return found
            }
            return null
        }
        return walk(root, 0)
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(8) {
            if (current == null) return null
            if (current!!.isClickable || current!!.isFocusable) return current
            current = current!!.parent
        }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty) return false
        val path = Path().apply { moveTo(bounds.centerX().toFloat(), bounds.centerY().toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
            .build()
        return dispatchGesture(gesture, null, null)
    }


    private fun showOverlay() {
        if (overlay != null || windowManager == null) return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            background = rounded(Color.rgb(17, 24, 39), dp(18), Color.rgb(61, 75, 102), dp(1))
            elevation = dp(10).toFloat()
        }
        val headerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val header = TextView(this).apply {
            text = "LHOPE BOT  •  CONTRÔLE"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(7), dp(8), dp(7))
        }
        headerRow.addView(header, LinearLayout.LayoutParams(0, dp(44), 1f))
        headerRow.addView(overlayButton("FERMER") { removeOverlay() }, LinearLayout.LayoutParams(dp(92), dp(44)))
        panel.addView(headerRow)
        statusView = TextView(this).apply {
            text = statusText
            textSize = 12f
            setTextColor(Color.rgb(194, 205, 224))
            setPadding(dp(5), dp(5), dp(5), dp(12))
        }
        panel.addView(statusView)
        val rowOne = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rowOne.addView(overlayButton("REDÉMARRER") { restartBot() }, overlayButtonParams())
        rowOne.addView(overlayButton("PAUSE") { pauseBot("Pause manuelle") }, overlayButtonParams())
        panel.addView(rowOne)
        val rowTwo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rowTwo.addView(overlayButton("REPRENDRE") { resumeBot() }, overlayButtonParams())
        rowTwo.addView(overlayButton("ARRÊTER") { stopBot("Arrêté") }, overlayButtonParams())
        panel.addView(rowTwo)
        val panelWidth = (resources.displayMetrics.widthPixels * 0.90f).toInt()
        val params = WindowManager.LayoutParams(
            panelWidth, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((resources.displayMetrics.widthPixels - panelWidth) / 2).coerceAtLeast(0)
            y = dp(90)
        }
        header.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startX = 0
            private var startY = 0
            override fun onTouch(view: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX; downRawY = event.rawY
                        startX = params.x; startY = params.y
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = (startX + (event.rawX - downRawX).toInt()).coerceIn(0, (resources.displayMetrics.widthPixels - panelWidth).coerceAtLeast(0))
                        params.y = (startY + (event.rawY - downRawY).toInt()).coerceAtLeast(0)
                        runCatching { windowManager?.updateViewLayout(panel, params) }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
                }
                return false
            }
        })
        runCatching { windowManager?.addView(panel, params); overlay = panel }
    }

    private fun overlayButtonParams() = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
        setMargins(dp(3), dp(3), dp(3), dp(3))
    }

    private fun rounded(color: Int, radius: Int, strokeColor: Int, strokeWidth: Int) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = radius.toFloat(); setStroke(strokeWidth, strokeColor)
        }

    private fun overlayButton(label: String, click: () -> Unit): Button =
        Button(this).apply {
            text = label; textSize = 11f; isAllCaps = false
            minHeight = dp(48); setPadding(dp(4), 0, dp(4), 0)
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(42, 55, 78), dp(12), Color.rgb(83, 101, 133), dp(1))
            setOnClickListener { click() }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun updateStatus(value: String) {
        statusText = value
        statusView?.text = value
    }

    private fun removeOverlay() {
        val view = overlay ?: return
        runCatching { windowManager?.removeView(view) }
        overlay = null; statusView = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (receiverRegistered) runCatching { unregisterReceiver(commandReceiver) }
        removeOverlay()
        super.onDestroy()
    }
}
