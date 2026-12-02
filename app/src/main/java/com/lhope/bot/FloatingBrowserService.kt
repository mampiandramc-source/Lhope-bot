package com.lhope.bot

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

class FloatingBrowserService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: View? = null
    private var fullPanel: LinearLayout? = null
    private var bubble: TextView? = null
    private var fullParams: WindowManager.LayoutParams? = null
    private var params: WindowManager.LayoutParams? = null
    private var browser: WebView? = null
    private var address: EditText? = null
    private var dashboard: TextView? = null
    private var playButton: Button? = null
    private val handler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("lhope_bot_settings", MODE_PRIVATE) }
    private var defaultUrl = "https://pr.social/tasks"
    private var phraseLink = "Lien sur instagram"
    private var phraseStart = "Commencer"
    private var phraseInstagram = "www.instagram.com"
    private var phraseTarget = "Zeze"
    private var phraseFullSeats = "Toutes les places sont prises"
    private var phraseVerified = "Continuer"
    private var phraseNext = "tâche suivante"
    private var goal = 20
    private var successes = 0
    private var step = 0
    private var taskPageUrl: String? = null
    private var running = false
    private var busy = false

    private val automationLoop = object : Runnable {
        override fun run() {
            if (!running || busy || browser == null) return
            performStep()
            if (running) handler.postDelayed(this, 1200)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (panel == null) showWindow()
        return START_NOT_STICKY
    }

    private fun loadSettings() {
        defaultUrl = prefs.getString("url", defaultUrl) ?: defaultUrl
        phraseLink = prefs.getString("link", phraseLink) ?: phraseLink
        phraseStart = prefs.getString("start", phraseStart) ?: phraseStart
        phraseInstagram = prefs.getString("instagram", phraseInstagram) ?: phraseInstagram
        phraseTarget = prefs.getString("target", phraseTarget) ?: phraseTarget
        phraseFullSeats = (prefs.getString("full_seats", phraseFullSeats) ?: phraseFullSeats).let {
            if (it.equals("toutes les places sont prise", ignoreCase = true)) "Toutes les places sont prises" else it
        }
        phraseVerified = (prefs.getString("verified", phraseVerified) ?: phraseVerified).let {
            if (it.equals("vérifié ma tâche", ignoreCase = true)) "Continuer" else it
        }
        prefs.edit().putString("full_seats", phraseFullSeats).putString("verified", phraseVerified).apply()
        phraseNext = prefs.getString("next_task", phraseNext) ?: phraseNext
        goal = prefs.getInt("goal", 20).coerceAtLeast(1)
        successes = prefs.getInt("successes", 0).coerceAtLeast(0)
    }

    private fun showWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        loadSettings()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xFF171C24.toInt(), dp(14))
            clipToOutline = true
            elevation = dp(12).toFloat()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(6), dp(5))
            setBackgroundColor(0xFF242C38.toInt())
        }
        val title = TextView(this).apply {
            text = "Lhope Bot"; textSize = 14f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(title)
        header.addView(windowControlButton("−") { minimizeWindow() })
        header.addView(windowControlButton("×") { closeWindow() })
        root.addView(header)

        dashboard = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(dp(12), dp(7), dp(8), dp(7))
            setBackgroundColor(0xFF202936.toInt())
        }
        root.addView(dashboard)

        val addressRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(7), dp(7), dp(4))
        }
        address = EditText(this).apply {
            setSingleLine(true); textSize = 13f; hint = "https://… ou rechercher"
            setTextColor(Color.WHITE); setHintTextColor(0xFF8D98A8.toInt())
            setPadding(dp(10), 0, dp(10), 0); background = rounded(0xFF293241.toInt(), dp(8))
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> loadAddress(); true }
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f)
        }
        addressRow.addView(address)
        addressRow.addView(smallButton("Go") { loadAddress() })
        root.addView(addressRow)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), dp(5))
        }
        actions.addView(smallButton("‹") { browser?.goBack() })
        actions.addView(smallButton("›") { browser?.goForward() })
        actions.addView(smallButton("↻") { browser?.reload() })
        actions.addView(smallButton("IG links") { extractInstagramLinks() })
        root.addView(actions)

        val botControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), dp(5))
        }
        playButton = smallButton("▶ Play") { startAutomation() }
        botControls.addView(playButton)
        botControls.addView(smallButton("⏸ Pause") { pauseAutomation() })
        botControls.addView(smallButton("⚙ Réglages") { showSettings() })
        root.addView(botControls)

        browser = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                override fun onPageFinished(view: WebView?, url: String?) {
                    address?.setText(url ?: "")
                    // Step 7 means the bot has requested browser Back after Zeze.
                    // Wait until the original task page has finished loading before verifying.
                    if (running && step == 8 && !url.isNullOrBlank() && url.contains("instagram.com", ignoreCase = true)) {
                        step = 4
                        refreshDashboard()
                    }
                    if (running && step == 7 && !url.isNullOrBlank() && url == taskPageUrl) {
                        step = 5
                        refreshDashboard()
                    }
                    refreshDashboard()
                }
            }
            webChromeClient = WebChromeClient()
            loadUrl(defaultUrl)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        root.addView(browser)

        val resizeBar = TextView(this).apply {
            text = "⤢  Redimensionner"; gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            textSize = 11f; setTextColor(0xFFB8C0CC.toInt())
            setPadding(dp(8), dp(2), dp(12), dp(7))
            setOnTouchListener { _, event -> handleResize(event, dp(230), dp(190)); true }
        }
        root.addView(resizeBar)
        header.setOnTouchListener { _, event -> handleDrag(event); true }

        val lp = WindowManager.LayoutParams(
            dp(340), dp(520), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18); y = dp(65)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        params = lp
        fullParams = lp
        fullPanel = root
        panel = root
        windowManager.addView(root, lp)
        refreshDashboard()
    }

    private var dragStartX = 0
    private var dragStartY = 0
    private var initialX = 0
    private var initialY = 0
    private var startWidth = 0
    private var startHeight = 0
    private var resizeX = 0f
    private var resizeY = 0f

    private fun handleDrag(event: MotionEvent): Boolean {
        val p = params ?: return true
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { dragStartX = event.rawX.toInt(); dragStartY = event.rawY.toInt(); initialX = p.x; initialY = p.y }
            MotionEvent.ACTION_MOVE -> {
                p.x = initialX + event.rawX.toInt() - dragStartX
                p.y = initialY + event.rawY.toInt() - dragStartY
                panel?.let { windowManager.updateViewLayout(it, p) }
            }
        }
        return true
    }

    private fun handleResize(event: MotionEvent, minWidth: Int, minHeight: Int): Boolean {
        val p = params ?: return true
        when (event.action) {
            MotionEvent.ACTION_DOWN -> { startWidth = p.width; startHeight = p.height; resizeX = event.rawX; resizeY = event.rawY }
            MotionEvent.ACTION_MOVE -> {
                val maxWidth = resources.displayMetrics.widthPixels
                val maxHeight = resources.displayMetrics.heightPixels
                p.width = max(minWidth, min(maxWidth, startWidth + (event.rawX - resizeX).toInt()))
                p.height = max(minHeight, min(maxHeight, startHeight + (event.rawY - resizeY).toInt()))
                panel?.let { windowManager.updateViewLayout(it, p) }
            }
        }
        return true
    }

    private fun loadAddress() {
        var value = address?.text?.toString()?.trim().orEmpty()
        if (value.isBlank()) return
        if (!value.contains("://")) {
            value = if (value.contains(".") && !value.contains(" ")) "https://$value"
            else "https://www.google.com/search?q=" + java.net.URLEncoder.encode(value, "UTF-8")
        }
        browser?.loadUrl(value)
    }

    private fun startAutomation() {
        running = true
        busy = false
        step = 0
        refreshDashboard()
        if (browser?.url.isNullOrBlank()) browser?.loadUrl(defaultUrl)
        handler.removeCallbacks(automationLoop)
        handler.postDelayed(automationLoop, 1000)
    }

    private fun pauseAutomation() {
        running = false
        handler.removeCallbacks(automationLoop)
        refreshDashboard()
    }

    private fun refreshDashboard() {
        dashboard?.text = "★  $successes / $goal réussites     •     " +
            (if (running) "BOT ACTIF" else "EN PAUSE") +
            "\nÉtape : " + when (step) {
                0 -> "Lien Instagram"
                1 -> "Commencer"
                2 -> "Vérification des places disponibles"
                3 -> "Clic sur ↗ (lien Instagram)"
                4 -> "Recherche de $phraseTarget"
                8 -> "Attente de l'ouverture Instagram"
                5 -> "Continuer"
                6 -> "Tâche suivante"
                else -> "Retour vers le site des tâches"
            }
        playButton?.text = if (running) "▶ Reprendre" else "▶ Play"
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 0) }
        fun field(label: String, value: String): EditText {
            val input = EditText(this).apply { setSingleLine(true); hint = label; setText(value); textSize = 14f }
            box.addView(input)
            return input
        }
        val urlInput = field("Site par défaut", defaultUrl)
        val linkInput = field("Texte du premier lien", phraseLink)
        val startInput = field("Texte du bouton commencer", phraseStart)
        val instaInput = field("Texte / domaine Instagram", phraseInstagram)
        val targetInput = field("Texte à cliquer sur Instagram", phraseTarget)
        val fullSeatsInput = field("Message si toutes les places sont prises", phraseFullSeats)
        val verifiedInput = field("Texte à cliquer après Instagram : Continuer", phraseVerified)
        val nextInput = field("Bouton tâche suivante", phraseNext)
        val goalInput = field("Nombre de réussites avant arrêt", goal.toString())
        val dialog = android.app.AlertDialog.Builder(this)
            .setTitle("Paramètres du robot")
            .setView(box)
            .setNeutralButton("Activer le toucher Android") { _, _ ->
                startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer") { _, _ ->
                defaultUrl = urlInput.text.toString().trim().ifBlank { defaultUrl }
                phraseLink = linkInput.text.toString().trim().ifBlank { phraseLink }
                phraseStart = startInput.text.toString().trim().ifBlank { phraseStart }
                phraseInstagram = instaInput.text.toString().trim().ifBlank { phraseInstagram }
                phraseTarget = targetInput.text.toString().trim().ifBlank { phraseTarget }
                phraseFullSeats = fullSeatsInput.text.toString().trim().ifBlank { phraseFullSeats }
                phraseVerified = verifiedInput.text.toString().trim().ifBlank { phraseVerified }
                phraseNext = nextInput.text.toString().trim().ifBlank { phraseNext }
                goal = goalInput.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: goal
                prefs.edit().putString("url", defaultUrl).putString("link", phraseLink)
                    .putString("start", phraseStart).putString("instagram", phraseInstagram)
                    .putString("target", phraseTarget).putString("full_seats", phraseFullSeats)
                    .putString("verified", phraseVerified).putString("next_task", phraseNext)
                    .putInt("goal", goal).apply()
                refreshDashboard()
                Toast.makeText(this, "Paramètres enregistrés", Toast.LENGTH_SHORT).show()
            }
            .create()

        // This dialog is hosted by an overlay Service, not an Activity.
        // Give its window the overlay type so Android accepts it on API 26+.
        dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        dialog.show()
    }

    private fun performStep() {
        // Save the task-page URL before opening Instagram so Back returns to this exact page.
        if (step == 3 && taskPageUrl.isNullOrBlank()) taskPageUrl = browser?.url
        val js = when (step) {
            0, 1, 4, 5, 6 -> {
                val phrase = when (step) {
                    0 -> phraseLink
                    1 -> phraseStart
                    4 -> phraseTarget
                    5 -> phraseVerified
                    else -> phraseNext
                }
                val term = JSONObject.quote(phrase)
                """
                    (function(){
                      function norm(s){return (s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLocaleLowerCase().replace(/\s+/g,' ').trim();}
                      var term=norm($term);
                      function visible(e){var r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.visibility!=='hidden'&&s.display!=='none'&&Number(s.opacity)!==0;}
                      function clickTarget(e){var n=e;for(var i=0;i<7&&n;i++,n=n.parentElement){if(n.matches&&n.matches('a,button,[role=button],[onclick],input[type=button],input[type=submit]'))return n;}return e;}
                      var all=Array.from(document.querySelectorAll('body *')).filter(function(e){return visible(e)&&e.children.length===0&&norm(e.innerText||e.textContent||'').includes(term);});
                      if(!all.length)return false;
                      var candidates=all.map(clickTarget).filter(visible);
                      candidates.sort(function(a,b){return a.getBoundingClientRect().top-b.getBoundingClientRect().top||a.getBoundingClientRect().left-b.getBoundingClientRect().left;});
                      var target=candidates[0]; if(!target)return false; target.click(); return true;
                    })();
                """.trimIndent()
            }
            2 -> {
                val fullSeats = JSONObject.quote(phraseFullSeats.lowercase())
                val fullSeatsPlural = JSONObject.quote("toutes les places sont prises")
                val fullSeatsSingular = JSONObject.quote("toutes les places sont prise")
                val next = JSONObject.quote(phraseNext)
                """
                    (function(){
                      function norm(s){return (s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLocaleLowerCase().replace(/\s+/g,' ').trim();}
                      var body=norm(document.body.innerText||document.body.textContent||'');
                      var unavailable=body.includes(norm($fullSeats))||body.includes(norm($fullSeatsPlural))||body.includes(norm($fullSeatsSingular));
                      if(!unavailable)return 'valid';
                      var term=norm($next);
                      function visible(e){var r=e.getBoundingClientRect(),s=getComputedStyle(e);return r.width>0&&r.height>0&&s.visibility!=='hidden'&&s.display!=='none'&&Number(s.opacity)!==0;}
                      function clickTarget(e){var n=e;for(var i=0;i<7&&n;i++,n=n.parentElement){if(n.matches&&n.matches('a,button,[role=button],[onclick],input[type=button],input[type=submit]'))return n;}return e;}
                      var all=Array.from(document.querySelectorAll('body *')).filter(function(e){return visible(e)&&e.children.length===0&&norm(e.innerText||e.textContent||'').includes(term);});
                      if(!all.length)return false;
                      var candidates=all.map(clickTarget).filter(visible);
                      candidates.sort(function(a,b){return a.getBoundingClientRect().top-b.getBoundingClientRect().top||a.getBoundingClientRect().left-b.getBoundingClientRect().left;});
                      if(!candidates.length)return false;
                      candidates[0].click(); return 'invalid_clicked';
                    })();
                """.trimIndent()
            }
            3 -> {
                // Use the two task headings as vertical landmarks, then return the
                // screen point of the Instagram arrow/link between them for a real Android tap.
                val upper = JSONObject.quote("Ouvrez le profil et suivez-le")
                val lower = JSONObject.quote("Confirmez votre abonnement")
                """
                    (function(){
                      function visible(e){
                        var r=e.getBoundingClientRect(),s=getComputedStyle(e);
                        return r.width>0&&r.height>0&&r.bottom>0&&r.top<innerHeight&&s.display!=='none'&&s.visibility!=='hidden'&&Number(s.opacity)!==0;
                      }
                      function norm(s){return (s||'').normalize('NFD').replace(/[\\u0300-\\u036f]/g,'').toLocaleLowerCase().replace(/\\s+/g,' ').trim();}
                      function smallestText(term){
                        var all=Array.from(document.querySelectorAll('body *')).filter(function(e){
                          return visible(e)&&norm(e.innerText||e.textContent||'').indexOf(norm(term))>=0;
                        });
                        all.sort(function(a,b){
                          return (a.innerText||a.textContent||'').length-(b.innerText||b.textContent||'').length;
                        });
                        return all[0]||null;
                      }
                      var top=smallestText($upper),bottom=smallestText($lower);
                      if(!top||!bottom)return 'landmarks_not_found';
                      var tr=top.getBoundingClientRect(),br=bottom.getBoundingClientRect();
                      var bandTop=tr.bottom,bandBottom=br.top;
                      if(bandBottom<=bandTop)return 'landmarks_overlap';
                      var candidates=Array.from(document.querySelectorAll('a[href],button,[role=button],[onclick],[tabindex]')).filter(function(e){
                        if(!visible(e))return false;
                        var r=e.getBoundingClientRect(),cy=(r.top+r.bottom)/2;
                        return cy>=bandTop&&cy<=bandBottom&&r.width>=18&&r.height>=18;
                      });
                      candidates.sort(function(a,b){
                        function score(e){
                          var r=e.getBoundingClientRect(),href=(e.getAttribute('href')||'')+' '+(e.href||'');
                          var s=/instagram\\.com|instagr\\.am/i.test(href)?100:0;
                          if(e.matches('a[href]'))s+=10;
                          // Prefer a compact arrow-sized hit target over a full-width row.
                          if(r.width<260)s+=8;
                          return s;
                        }
                        return score(b)-score(a)||
                          (a.getBoundingClientRect().width*a.getBoundingClientRect().height)-
                          (b.getBoundingClientRect().width*b.getBoundingClientRect().height);
                      });
                      var target=candidates.find(function(e){
                        var h=(e.getAttribute('href')||'')+' '+(e.href||'');
                        return /instagram\\.com|instagr\\.am/i.test(h);
                      })||candidates[0];
                      if(!target)return 'tap_target_not_found';
                      var r=target.getBoundingClientRect();
                      var x=r.left+r.width/2, y=r.top+r.height/2;
                      if(!isFinite(x)||!isFinite(y))return 'tap_target_not_found';
                      return 'tap:'+Math.round(x)+','+Math.round(y);
                    })();
                """.trimIndent()
            }
            else -> return
        }
        busy = true
        browser?.evaluateJavascript(js) { result ->
            busy = false
            if (!running) return@evaluateJavascript
            when (step) {
                2 -> when (result) {
                    "\"valid\"" -> { step = 3; refreshDashboard() }
                    "\"invalid_clicked\"" -> { step = 1; refreshDashboard() }
                }
                3 -> {
                    val value = try { org.json.JSONTokener(result).nextValue() as? String ?: "" } catch (_: Exception) { "" }
                    when {
                        value.startsWith("tap:") -> {
                            if (!LhopeAccessibilityService.isEnabled()) {
                                running = false
                                refreshDashboard()
                                Toast.makeText(this, "Active d'abord Lhope Bot dans Paramètres > Accessibilité pour autoriser le vrai toucher.", Toast.LENGTH_LONG).show()
                            } else {
                                val coords = value.removePrefix("tap:").split(",")
                                val x = coords.getOrNull(0)?.toFloatOrNull()
                                val y = coords.getOrNull(1)?.toFloatOrNull()
                                val view = browser
                                if (x == null || y == null || view == null) {
                                    running = false
                                    refreshDashboard()
                                    Toast.makeText(this, "Coordonnées de la flèche invalides.", Toast.LENGTH_LONG).show()
                                } else {
                                    val location = IntArray(2)
                                    view.getLocationOnScreen(location)
                                    val screenX = location[0] + x * view.scale
                                    val screenY = location[1] + y * view.scale
                                    LhopeAccessibilityService.tapAt(screenX, screenY) { ok ->
                                        if (!running) return@tapAt
                                        if (ok) {
                                            step = 8
                                            refreshDashboard()
                                        } else {
                                            running = false
                                            refreshDashboard()
                                            Toast.makeText(this, "Android n'a pas pu effectuer le toucher sur ↗.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                        value == "landmarks_not_found" -> {
                            running = false
                            refreshDashboard()
                            Toast.makeText(this, "Les deux textes repères de la tâche n'ont pas été trouvés.", Toast.LENGTH_LONG).show()
                        }
                        value == "landmarks_overlap" || value == "tap_target_not_found" -> {
                            running = false
                            refreshDashboard()
                            Toast.makeText(this, "La zone entre les deux textes a été repérée, mais le bouton Instagram n'a pas été localisé.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                4 -> if (result == "true") {
                    // Use the WebView navigation history, exactly like pressing the Back button.
                    step = 7
                    refreshDashboard()
                    if (browser?.canGoBack() == true) {
                        browser?.goBack()
                    } else {
                        // No previous page in history: don't fake a reload; pause and report it.
                        running = false
                        step = 4
                        refreshDashboard()
                        Toast.makeText(this, "Impossible de revenir : historique de navigation vide.", Toast.LENGTH_LONG).show()
                    }
                }
                6 -> if (result == "true") {
                    successes++
                    prefs.edit().putInt("successes", successes).apply()
                    step = 0
                    taskPageUrl = null
                    refreshDashboard()
                    if (successes >= goal) {
                        running = false
                        handler.removeCallbacks(automationLoop)
                        refreshDashboard()
                        Toast.makeText(this, "Objectif atteint ! $successes étoiles.", Toast.LENGTH_LONG).show()
                    }
                }
                else -> if (result == "true") {
                    step++
                    refreshDashboard()
                }
            }
        } ?: run { busy = false }
    }

    private fun extractInstagramLinks() {
        val js = """
            (function() {
              var found = [];
              document.querySelectorAll('a[href]').forEach(function(a) {
                try { var u = new URL(a.href); if ((u.hostname === 'instagram.com' || u.hostname.endsWith('.instagram.com')) && !found.includes(u.href)) found.push(u.href); } catch (e) {}
              });
              return JSON.stringify(found);
            })();
        """.trimIndent()
        browser?.evaluateJavascript(js) { raw ->
            try {
                val decoded = org.json.JSONTokener(raw).nextValue() as? String ?: "[]"
                val links = JSONArray(decoded)
                if (links.length() == 0) {
                    Toast.makeText(this, "Aucun lien Instagram trouvé sur cette page.", Toast.LENGTH_SHORT).show()
                    return@evaluateJavascript
                }
                val items = Array(links.length()) { i -> links.getString(i) }
                android.app.AlertDialog.Builder(this).setTitle("Liens Instagram (${items.size})")
                    .setItems(items) { _, which -> browser?.loadUrl(items[which]) }
                    .setNegativeButton("Fermer", null).show()
            } catch (_: Exception) { Toast.makeText(this, "Impossible de lire les liens de cette page.", Toast.LENGTH_SHORT).show() }
        }
    }

    private fun windowControlButton(label: String, action: () -> Unit): Button {
        val d = resources.displayMetrics.density
        return Button(this).apply {
            text = label; textSize = 21f; minWidth = (48*d).toInt(); minimumWidth = (48*d).toInt()
            minHeight = (44*d).toInt(); minimumHeight = (44*d).toInt(); setPadding(0,0,0,0)
            layoutParams = LinearLayout.LayoutParams((48*d).toInt(),(44*d).toInt()).apply { marginStart=(3*d).toInt(); marginEnd=(3*d).toInt() }
            setOnClickListener { action() }
        }
    }

    private fun smallButton(label: String, action: () -> Unit) = Button(this).apply {
        val d = resources.displayMetrics.density
        text = label; textSize = 12f; minWidth = (48*d).toInt(); minimumWidth = (48*d).toInt()
        minHeight = (48*d).toInt(); minimumHeight = (48*d).toInt(); setPadding((8*d).toInt(),0,(8*d).toInt(),0)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,(48*d).toInt()).apply { marginStart=(2*d).toInt(); marginEnd=(2*d).toInt() }
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }

    private fun minimizeWindow() {
        val full = fullPanel ?: return
        val original = fullParams ?: return
        try { windowManager.removeView(full) } catch (_: Exception) {}
        val d = resources.displayMetrics.density
        val size = (58*d).toInt()
        val mini = TextView(this).apply {
            text="L"; textSize=23f; setTypeface(null,Typeface.BOLD); setTextColor(Color.WHITE); gravity=Gravity.CENTER
            background=GradientDrawable().apply { setColor(0xFF26364A.toInt()); setStroke((2*d).toInt(),0xFFDA3348.toInt()); cornerRadius=size/2f }
            elevation=12*d; contentDescription="Réouvrir Lhope Bot"
        }
        val mp=WindowManager.LayoutParams(size,size,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,PixelFormat.TRANSLUCENT).apply {
            gravity=Gravity.TOP or Gravity.START; x=original.x; y=original.y
        }
        var downX=0f; var downY=0f; var originX=0; var originY=0; var moved=false
        mini.setOnTouchListener { _,e -> when(e.action){
            MotionEvent.ACTION_DOWN->{downX=e.rawX;downY=e.rawY;originX=mp.x;originY=mp.y;moved=false;true}
            MotionEvent.ACTION_MOVE->{val dx=(e.rawX-downX).toInt();val dy=(e.rawY-downY).toInt();if(kotlin.math.abs(dx)>8||kotlin.math.abs(dy)>8)moved=true;mp.x=originX+dx;mp.y=originY+dy;try{windowManager.updateViewLayout(mini,mp)}catch(_:Exception){};true}
            MotionEvent.ACTION_UP->{if(!moved)restoreWindow();true}
            else->true
        }}
        bubble=mini;panel=mini;params=mp;windowManager.addView(mini,mp)
    }

    private fun restoreWindow() {
        val mini=bubble?:return
        try{windowManager.removeView(mini)}catch(_:Exception){}
        bubble=null
        val full=fullPanel?:return
        val p=fullParams?:return
        val sw=resources.displayMetrics.widthPixels;val sh=resources.displayMetrics.heightPixels
        p.x=p.x.coerceIn(0,max(0,sw-p.width));p.y=p.y.coerceIn(0,max(0,sh-p.height))
        panel=full;params=p;windowManager.addView(full,p)
    }

    private fun closeWindow() {
        running=false;handler.removeCallbacks(automationLoop)
        try{panel?.let{windowManager.removeView(it)}}catch(_:Exception){}
        if(fullPanel!==panel)try{fullPanel?.let{windowManager.removeView(it)}}catch(_:Exception){}
        panel=null;fullPanel=null;bubble=null;browser?.destroy();browser=null;stopSelf()
    }

    override fun onDestroy() {
        running=false;handler.removeCallbacks(automationLoop)
        panel?.let{try{windowManager.removeView(it)}catch(_:Exception){}}
        if(fullPanel!==panel)fullPanel?.let{try{windowManager.removeView(it)}catch(_:Exception){}}
        panel=null;fullPanel=null;bubble=null;browser?.destroy();browser=null
        super.onDestroy()
    }
}