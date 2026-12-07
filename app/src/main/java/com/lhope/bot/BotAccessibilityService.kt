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
        const val ACTION_SYNC = "com.lhope.bot.SYNC"
        const val ACTION_OPEN_DIAGNOSTIC = "com.lhope.bot.OPEN_DIAGNOSTIC"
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
    private var quotaView: TextView? = null
    private var quotaCount = 0
    private var quotaTarget = 16
    private var loopCountdown: Runnable? = null
    private var pendingVerificationText = ""
    private var pendingVerificationDeadline = 0L
    private var pendingVerificationNextIndex = 0
    private var pendingVerificationCountsQuota = false
    private var pendingVerificationTitle = ""
    private var receiverRegistered = false

    private val commandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_START -> startBot()
                ACTION_SCAN -> scanVisibleScreen()
                ACTION_SYNC -> syncCurrentScreen()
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
            addAction(ACTION_START); addAction(ACTION_PAUSE); addAction(ACTION_RESUME); addAction(ACTION_STOP); addAction(ACTION_RESTART); addAction(ACTION_SCAN); addAction(ACTION_SYNC)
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
        stopLoopCountdown()
        currentIndex = 0; running = true; paused = false; waitingForTrigger = false; missingSince = 0L
        quotaCount = 0
        clearPendingVerification()
        quotaTarget = kotlin.random.Random.nextInt(16, 23)
        updateQuotaDisplay()
        showOverlay()
        updateStatus("Bot actif • action 1/${scenario.actions.size}")
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun pauseBot(reason: String) {
        stopLoopCountdown()
        paused = true; running = false
        handler.removeCallbacks(tick)
        updateStatus("EN PAUSE • $reason")
        showOverlay()
    }


    private fun restartBot() {
        stopLoopCountdown()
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
        quotaCount = 0
        clearPendingVerification()
        quotaTarget = kotlin.random.Random.nextInt(16, 23)
        updateQuotaDisplay()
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
        stopLoopCountdown()
        running = false; paused = false; waitingForTrigger = false
        handler.removeCallbacks(tick)
        updateStatus(reason)
        removeOverlay()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running || paused) return
            val pendingAction = scenario.actions.getOrNull(currentIndex)
            if (pendingAction?.actionType == "QUETTA" || pendingAction?.actionType == "BACK") {
                if (openQuetta()) {
                    missingSince = 0L
                    currentIndex++
                    updateStatus("Quetta au premier plan • ${pendingAction.title}")
                    handler.postDelayed(this, scenario.delayMs)
                } else {
                    pauseBot("Quetta introuvable • vérifie son installation")
                }
                return
            }
            val root = rootInActiveWindow
            if (root == null) {
                handleNoMatch("Écran inaccessible")
                return
            }
            val activePackage = root.packageName?.toString().orEmpty()
            if (pendingVerificationText.isNotBlank()) {
                if (findTextNode(root, pendingVerificationText) != null) {
                    val verifiedText = pendingVerificationText
                    val verifiedTitle = pendingVerificationTitle
                    currentIndex = pendingVerificationNextIndex
                    clearPendingVerification()
                    updateStatus("Tâche vérifiée • $verifiedTitle")
                    handler.postDelayed(this, scenario.delayMs)
                } else if (System.currentTimeMillis() >= pendingVerificationDeadline) {
                    val expected = pendingVerificationText
                    clearPendingVerification()
                    pauseBot("Vérification non trouvée : $expected")
                } else {
                    updateStatus("Vérification en attente : $pendingVerificationText")
                    handler.postDelayed(this, 500L)
                }
                return
            }
            // Le bot suit l'application actuellement au premier plan, y compris Instagram Lite.
            // Les actions restent limitées aux textes explicitement configurés par l'utilisateur.

            if (waitingForTrigger) {
                val trigger = findTextNode(root, scenario.restartTrigger)
                if (trigger != null) {
                    waitingForTrigger = false
                    currentIndex = 0
                    missingSince = 0L
                    if (recordCompletedLoop()) return
                    val randomLoopDelay = kotlin.random.Random.nextLong(17_000L, 25_001L)
                    startLoopCountdown(randomLoopDelay)
                    handler.postDelayed(this, randomLoopDelay)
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
                    if (action.verifyText.isNotBlank()) {
                        pendingVerificationText = action.verifyText.trim()
                        pendingVerificationDeadline = System.currentTimeMillis() + scenario.searchTimeoutMs
                        pendingVerificationNextIndex = next
                        pendingVerificationTitle = action.title
                        updateStatus("Clic effectué • vérification : ${action.verifyText}")
                        handler.postDelayed(this, 500L)
                    } else {
                        currentIndex = next
                        updateStatus("Cliqué • ${action.title}")
                        handler.postDelayed(this, scenario.delayMs)
                    }
                } else handleNoMatch("Texte trouvé mais non cliquable : ${action.findText}")
                return
            }

            // Si le lien Instagram est absent et que Quetta indique que toutes les tâches sont prises,
            // cliquer explicitement sur « Tâche suivante », puis reprendre le scénario depuis le début.
            val capacityMessage = listOf(
                "toutes les tâches sont prises",
                "toutes les taches sont prises",
                "toutes les tâche sont prises",
                "toutes les tache sont prises",
                "toutes les places sont prises",
                "toutes les place sont prises"
            ).firstOrNull { findTextNode(root, it) != null }
            if (capacityMessage != null) {
                val nextTask = findTextNode(root, "tâche suivante")
                    ?: findTextNode(root, "tache suivante")
                if (nextTask != null && clickNode(nextTask)) {
                    currentIndex = 0
                    waitingForTrigger = false
                    missingSince = 0L
                    updateStatus("Aucune tâche disponible • « Tâche suivante » cliqué")
                    handler.postDelayed(this, scenario.delayMs)
                } else {
                    handleNoMatch("Message de tâches prises détecté, mais « Tâche suivante » introuvable")
                }
                return
            }

            val condition = action.conditions.firstOrNull { findTextNode(root, it.whenText) != null }
            if (condition != null) {
                val match = findTextNode(root, condition.whenText)
                val target = if (condition.clickText.isBlank()) match else findTextNode(root, condition.clickText) ?: match
                if (target != null && clickNode(target)) {
                    missingSince = 0L
                    val fullCapacity = condition.whenText.contains("places sont prises", ignoreCase = true) || condition.whenText.contains("toutes les places", ignoreCase = true)
                    if ((condition.nextActionNumber == -1 || fullCapacity) && scenario.loopEnabled) {
                        currentIndex = 0
                        waitingForTrigger = false
                        missingSince = 0L
                        updateStatus("Places prises • tâche suivante • reprise immédiate")
                        handler.post(this)
                    } else {
                        currentIndex = condition.nextActionNumber.takeIf { it > 0 }?.minus(1) ?: (currentIndex + 1)
                        updateStatus("Condition détectée • ${condition.whenText}")
                        handler.postDelayed(this, scenario.delayMs)
                    }
                } else handleNoMatch("Condition trouvée mais clic impossible")
                return
            }

            handleNoMatch("Introuvable : ${action.findText} (et aucune condition)")
        }
    }

    private fun openQuetta(): Boolean {
        val packageNames = listOf("net.quetta.browser", "net.quetta.browser.official")
        for (packageName in packageNames) {
            val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: continue
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            return try {
                startActivity(launchIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    private fun clearPendingVerification() {
        pendingVerificationText = ""
        pendingVerificationDeadline = 0L
        pendingVerificationNextIndex = 0
        pendingVerificationTitle = ""
    }

    private fun startLoopCountdown(delayMs: Long) {
        stopLoopCountdown()
        val deadline = System.currentTimeMillis() + delayMs
        val countdown = object : Runnable {
            override fun run() {
                if (!running || paused) {
                    loopCountdown = null
                    return
                }
                val remainingMs = deadline - System.currentTimeMillis()
                if (remainingMs <= 0L) {
                    updateStatus("Reprise de la boucle…")
                    loopCountdown = null
                    return
                }
                val seconds = (remainingMs + 999L) / 1000L
                updateStatus("Prochaine boucle : ${seconds}s")
                handler.postDelayed(this, 250L)
            }
        }
        loopCountdown = countdown
        countdown.run()
    }

    private fun stopLoopCountdown() {
        loopCountdown?.let { handler.removeCallbacks(it) }
        loopCountdown = null
    }

    private fun recordCompletedLoop(): Boolean {
        quotaCount++
        updateQuotaDisplay()
        if (quotaCount >= quotaTarget) {
            pauseBot("Quota atteinte • $quotaCount followed")
            return true
        }
        return false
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
        val panelWidth = minOf(dp(280), resources.displayMetrics.widthPixels - dp(16))
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(7))
            background = rounded(Color.rgb(15, 22, 36), dp(15), Color.rgb(58, 75, 105), dp(1))
            elevation = dp(9).toFloat()
        }
        val headerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val header = TextView(this).apply {
            text = "LHOPE BOT  •  DÉPLACER"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(190, 205, 230))
            setPadding(dp(4), dp(3), dp(4), dp(3))
        }
        headerRow.addView(header, LinearLayout.LayoutParams(0, dp(25), 1f))
        headerRow.addView(overlayButton("×", { removeOverlay() }, 17f), LinearLayout.LayoutParams(dp(34), dp(30)))
        panel.addView(headerRow)
        statusView = TextView(this).apply {
            text = statusText
            textSize = 10f
            maxLines = 1
            setTextColor(Color.rgb(194, 205, 224))
            setPadding(dp(4), dp(1), dp(4), dp(5))
        }
        panel.addView(statusView)
        quotaView = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(255, 205, 115))
            setPadding(dp(4), dp(1), dp(4), dp(5))
        }
        panel.addView(quotaView)
        updateQuotaDisplay()
        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        controls.addView(overlayButton("▶", { resumeBot() }, 16f), compactButtonParams())
        controls.addView(overlayButton("Ⅱ", { pauseBot("Pause manuelle") }, 16f), compactButtonParams())
        controls.addView(overlayButton("↻", { restartBot() }, 16f), compactButtonParams())
        controls.addView(overlayButton("Diag", { openDiagnostic() }, 10f), compactButtonParams())
        controls.addView(overlayButton("⟳", { syncCurrentScreen() }, 16f), compactButtonParams())
        panel.addView(controls)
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

    private fun compactButtonParams() = LinearLayout.LayoutParams(0, dp(39), 1f).apply {
        setMargins(dp(2), dp(1), dp(2), dp(1))
    }

    private fun rounded(color: Int, radius: Int, strokeColor: Int, strokeWidth: Int) =
        GradientDrawable().apply {
            setColor(color); cornerRadius = radius.toFloat(); setStroke(strokeWidth, strokeColor)
        }

    private fun overlayButton(label: String, click: () -> Unit, size: Float = 16f): Button =
        Button(this).apply {
            text = label; textSize = size; isAllCaps = false
            minHeight = dp(36); minimumHeight = dp(36); minimumWidth = 0
            setPadding(dp(1), 0, dp(1), 0)
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(39, 53, 77), dp(10), Color.rgb(77, 96, 128), dp(1))
            setOnClickListener { click() }
        }

    private fun openDiagnostic() {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_DIAGNOSTIC
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        handler.postDelayed({ scanVisibleScreen() }, 350L)
    }

    private fun syncCurrentScreen() {
        val root = rootInActiveWindow
        if (root == null) {
            updateStatus("Sync impossible • écran inaccessible")
            return
        }
        missingSince = 0L
        val app = root.packageName?.toString()?.substringAfterLast('.') ?: "application"
        var count = 0
        fun countNodes(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 30 || count >= 300) return
            count++
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                countNodes(child, depth + 1)
            }
        }
        countNodes(root, 0)
        updateStatus("Synchronisé • $app • $count éléments")
        if (running && !paused) {
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, 250L)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun updateStatus(value: String) {
        statusText = value
        statusView?.text = value
    }

    private fun updateQuotaDisplay() {
        quotaView?.text = "$quotaCount/$quotaTarget followed"
    }

    private fun removeOverlay() {
        val view = overlay ?: return
        runCatching { windowManager?.removeView(view) }
        overlay = null; statusView = null; quotaView = null
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (receiverRegistered) runCatching { unregisterReceiver(commandReceiver) }
        removeOverlay()
        super.onDestroy()
    }
}
