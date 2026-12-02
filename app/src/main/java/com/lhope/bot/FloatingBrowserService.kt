package com.lhope.bot

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (panel == null) showWindow()
        return START_NOT_STICKY
    }

    private fun showWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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

        browser = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                override fun onPageFinished(view: WebView?, url: String?) { address?.setText(url ?: "") }
            }
            webChromeClient = WebChromeClient()
            loadUrl("https://www.google.com")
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

        val layoutParams = WindowManager.LayoutParams(
            dp(340), dp(480), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18); y = dp(90)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        params = layoutParams
        fullParams = layoutParams
        fullPanel = root
        panel = root
        windowManager.addView(root, layoutParams)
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
            MotionEvent.ACTION_DOWN -> {
                dragStartX = event.rawX.toInt(); dragStartY = event.rawY.toInt()
                initialX = p.x; initialY = p.y
            }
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
            MotionEvent.ACTION_DOWN -> {
                startWidth = p.width; startHeight = p.height
                resizeX = event.rawX; resizeY = event.rawY
            }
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

    private fun extractInstagramLinks() {
        val js = """
            (function() {
              var found = [];
              document.querySelectorAll('a[href]').forEach(function(a) {
                try {
                  var u = new URL(a.href);
                  if (u.hostname === 'instagram.com' || u.hostname.endsWith('.instagram.com')) {
                    if (!found.includes(u.href)) found.push(u.href);
                  }
                } catch (e) {}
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
                android.app.AlertDialog.Builder(this)
                    .setTitle("Liens Instagram (${items.size})")
                    .setItems(items) { _, which -> browser?.loadUrl(items[which]) }
                    .setNegativeButton("Fermer", null).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Impossible de lire les liens de cette page.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun windowControlButton(label: String, action: () -> Unit): Button {
        val density = resources.displayMetrics.density
        return Button(this).apply {
            text = label
            textSize = 21f
            minWidth = (48 * density).toInt()
            minimumWidth = (48 * density).toInt()
            minHeight = (44 * density).toInt()
            minimumHeight = (44 * density).toInt()
            setPadding(0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                (48 * density).toInt(),
                (44 * density).toInt()
            ).apply {
                marginStart = (3 * density).toInt()
                marginEnd = (3 * density).toInt()
            }
            setOnClickListener { action() }
        }
    }

    private fun smallButton(label: String, action: () -> Unit) = Button(this).apply {
        val density = resources.displayMetrics.density
        text = label
        textSize = 12f
        minWidth = (48 * density).toInt()
        minimumWidth = (48 * density).toInt()
        minHeight = (48 * density).toInt()
        minimumHeight = (48 * density).toInt()
        setPadding((10 * density).toInt(), 0, (10 * density).toInt(), 0)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            (48 * density).toInt()
        ).apply {
            marginStart = (2 * density).toInt()
            marginEnd = (2 * density).toInt()
        }
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius.toFloat()
    }

    private fun minimizeWindow() {
        val full = fullPanel ?: return
        val original = fullParams ?: return
        try { windowManager.removeView(full) } catch (_: Exception) {}
        val density = resources.displayMetrics.density
        val size = (58 * density).toInt()
        val mini = TextView(this).apply {
            text = "L"
            textSize = 23f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0xFF26364A.toInt())
                setStroke((2 * density).toInt(), 0xFFDA3348.toInt())
                cornerRadius = size / 2f
            }
            elevation = 12 * density
            contentDescription = "Réouvrir Lhope Bot"
        }
        val miniParams = WindowManager.LayoutParams(
            size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = original.x
            y = original.y
        }
        var downX = 0f
        var downY = 0f
        var originX = 0
        var originY = 0
        var moved = false
        mini.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    originX = miniParams.x; originY = miniParams.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    miniParams.x = originX + dx
                    miniParams.y = originY + dy
                    try { windowManager.updateViewLayout(mini, miniParams) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) restoreWindow()
                    true
                }
                else -> true
            }
        }
        bubble = mini
        panel = mini
        params = miniParams
        windowManager.addView(mini, miniParams)
    }

    private fun restoreWindow() {
        val mini = bubble ?: return
        try { windowManager.removeView(mini) } catch (_: Exception) {}
        bubble = null
        val full = fullPanel ?: return
        val p = fullParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        p.x = p.x.coerceIn(0, max(0, screenW - p.width))
        p.y = p.y.coerceIn(0, max(0, screenH - p.height))
        panel = full
        params = p
        windowManager.addView(full, p)
    }

    private fun closeWindow() {
        try { panel?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        if (fullPanel !== panel) {
            try { fullPanel?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        }
        panel = null
        fullPanel = null
        bubble = null
        browser?.destroy(); browser = null
        stopSelf()
    }

    override fun onDestroy() {
        panel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        if (fullPanel !== panel) fullPanel?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panel = null; fullPanel = null; bubble = null
        browser?.destroy(); browser = null
        super.onDestroy()
    }
}
