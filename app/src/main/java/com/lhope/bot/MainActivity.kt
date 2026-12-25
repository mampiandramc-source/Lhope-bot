package com.lhope.bot

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.text.InputType

class MainActivity : Activity() {
    private val REQUEST_EXPORT_SETTINGS = 4101
    private val REQUEST_IMPORT_SETTINGS = 4102

    private lateinit var root: LinearLayout
    private var scenario = BotScenario()
    private var diagnosticDialog: AlertDialog? = null
    private var diagnosticText: TextView? = null
    private val diagnosticReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BotAccessibilityService.ACTION_SCAN_RESULT) {
                diagnosticText?.text = intent.getStringExtra("report") ?: "Aucun résultat."
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scenario = ScenarioStore.load(this)
        val filter = IntentFilter(BotAccessibilityService.ACTION_SCAN_RESULT)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(diagnosticReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(diagnosticReceiver, filter)
        buildScreen()
        if (intent?.action == BotAccessibilityService.ACTION_OPEN_DIAGNOSTIC) showDiagnostic()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == BotAccessibilityService.ACTION_OPEN_DIAGNOSTIC) showDiagnostic()
    }

    private fun buildScreen() {
        val scroll = ScrollView(this)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(28))
            setBackgroundColor(Color.rgb(13, 18, 31))
        }
        scroll.addView(root)
        setContentView(scroll)

        text("LHOPE BOT", 25, Color.WHITE, true)
        text("Automatisation intelligente • Chrome & Quetta", 13, Color.LTGRAY)
        space(16)

        val diagnostic = button("VOIR CE QUE LE BOT VOIT", Color.rgb(30, 119, 135))
        diagnostic.setOnClickListener { showDiagnostic() }
        root.addView(diagnostic, matchWrap())
        text("Analyse les textes, descriptions et éléments cliquables visibles pour Android.", 12, Color.LTGRAY)
        space(10)

        val access = button("1. Activer l'accès à l'écran")
        access.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        root.addView(access, matchWrap())

        val status = TextView(this).apply {
            text = "Autorise « Lhope Bot » dans les paramètres d'accessibilité, puis reviens ici."
            textSize = 13f
            setTextColor(Color.rgb(190, 200, 220))
            setPadding(0, dp(9), 0, dp(14))
        }
        root.addView(status)

        text("PARAMÈTRES", 16, Color.WHITE, true)
        val settingsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val exportSettings = button("Exporter JSON", Color.rgb(44, 103, 133))
        exportSettings.setOnClickListener {
            save()
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "lhope-bot-settings.json")
            }
            startActivityForResult(intent, REQUEST_EXPORT_SETTINGS)
        }
        settingsRow.addView(exportSettings, weightParams())
        val importSettings = button("Importer JSON", Color.rgb(73, 91, 132))
        importSettings.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent, REQUEST_IMPORT_SETTINGS)
        }
        settingsRow.addView(importSettings, weightParams())
        root.addView(settingsRow, matchWrap())
        text("Sauvegarde ou restaure le scénario complet : actions, conditions et délais.", 11, Color.LTGRAY)
        space(10)

        text("SCÉNARIO", 16, Color.WHITE, true)
        space(8)
        val loop = CheckBox(this).apply {
            text = "Activer la boucle conditionnelle"
            setTextColor(Color.WHITE)
            isChecked = scenario.loopEnabled
            buttonTintList = android.content.res.ColorStateList.valueOf(Color.rgb(160, 115, 255))
            setOnCheckedChangeListener { _, checked ->
                scenario = scenario.copy(loopEnabled = checked); save()
            }
        }
        root.addView(loop)
        text("Mot qui déclenche le redémarrage de la séquence", 12, Color.LTGRAY)
        val trigger = EditText(this).apply {
            setSingleLine()
            hint = "Ex. : Continuer"
            setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setText(scenario.restartTrigger)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(29, 37, 55))
        }
        root.addView(trigger, matchWrap())
        trigger.addTextChangedListener(SimpleTextWatcher { scenario = scenario.copy(restartTrigger = it); save() })
        space(10)
        text("Délai aléatoire avant le premier geste de la boucle", 12, Color.LTGRAY, true)
        text("Automatique : entre 17 et 25 secondes après la détection du mot déclencheur. Une nouvelle durée est tirée à chaque cycle.", 12, Color.rgb(190, 200, 220))


        space(10)
        text("Délai après chaque clic (ms)", 12, Color.LTGRAY)
        val delay = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setText(scenario.delayMs.toString())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(29, 37, 55))
        }
        root.addView(delay, matchWrap())
        delay.addTextChangedListener(SimpleTextWatcher {
            scenario = scenario.copy(delayMs = (it.toLongOrNull() ?: 1200L).coerceIn(200L, 30000L)); save()
        })

        space(18)
        text("ACTIONS", 16, Color.WHITE, true)
        text("Le bot cherche le texte principal. Si absent, il teste les conditions dans l'ordre.", 12, Color.LTGRAY)
        space(8)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list, matchWrap())
        scenario.actions.forEachIndexed { index, action ->
            list.addView(actionCard(index, action))
        }

        val add = button("+  Ajouter une action")
        add.setOnClickListener { editAction(null, -1) }
        root.addView(add, matchWrap())
        space(16)

        val start = button("DÉMARRER LE BOT", Color.rgb(105, 72, 190))
        start.setOnClickListener {
            save()
            if (scenario.actions.isEmpty()) {
                toast("Ajoute au moins une action.")
            } else if (scenario.loopEnabled && scenario.restartTrigger.isBlank()) {
                toast("Indique le mot qui déclenche le redémarrage.")
            } else {
                sendBotCommand(BotAccessibilityService.ACTION_START)
                toast("Démarrage demandé. Le panneau flottant apparaît si le service est actif.")
            }
        }
        root.addView(start, matchWrap())
        val stop = button("ARRÊTER LE BOT", Color.rgb(125, 48, 58))
        stop.setOnClickListener { sendBotCommand(BotAccessibilityService.ACTION_STOP) }
        root.addView(stop, matchWrap())
        text("Sécurité : si aucun texte principal ou aucune condition n'est trouvé pendant 10 secondes, le bot se met en pause sans cliquer.", 12, Color.rgb(255, 190, 110))
    }


    private fun showDiagnostic() {
        val content = TextView(this).apply {
            text = "Analyse de l'écran en cours…\n\nAssure-toi que Quetta ou Chrome est ouvert et que l'accès Accessibilité de LHope Bot est activé."
            textSize = 14f
            setTextColor(Color.rgb(225, 230, 240))
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        diagnosticText = content
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(13, 18, 31))
            addView(content)
        }
        diagnosticDialog = AlertDialog.Builder(this)
            .setTitle("DIAGNOSTIC DE L'ÉCRAN")
            .setView(scroll)
            .setPositiveButton("FERMER", null)
            .setNeutralButton("ANALYSER À NOUVEAU") { _, _ ->
                content.text = "Nouvelle analyse en cours…"
                sendBotCommand(BotAccessibilityService.ACTION_SCAN)
            }
            .create()
        diagnosticDialog?.show()
        diagnosticDialog?.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.92f).toInt(),
            (resources.displayMetrics.heightPixels * 0.78f).toInt()
        )
        sendBotCommand(BotAccessibilityService.ACTION_SCAN)
    }

    @Deprecated("Legacy document picker callback for Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            when (requestCode) {
                REQUEST_EXPORT_SETTINGS -> {
                    contentResolver.openOutputStream(uri)?.use { output ->
                        output.write(ScenarioStore.exportRaw(this).toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("Impossible d'ouvrir le fichier de destination.")
                    toast("Paramètres exportés.")
                }
                REQUEST_IMPORT_SETTINGS -> {
                    val raw = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Impossible de lire le fichier.")
                    ScenarioStore.importRaw(this, raw)
                    scenario = ScenarioStore.load(this)
                    refresh()
                    toast("Paramètres importés.")
                }
            }
        } catch (error: Exception) {
            toast("Import/export impossible : ${error.message ?: "fichier invalide"}")
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(diagnosticReceiver) }
        diagnosticDialog = null
        diagnosticText = null
        super.onDestroy()
    }

    private fun actionCard(index: Int, action: BotAction): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.rgb(25, 33, 50))
        }
        val heading = TextView(this).apply {
            text = "ACTION ${index + 1}  •  ${action.title}"
            textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
        }
        card.addView(heading)
        textInto(card, if (action.actionType == "QUETTA" || action.actionType == "BACK") "Type : RETOUR ANDROID" else "Chercher : ${action.findText}", 13, Color.rgb(205, 212, 228))
        if (action.verifyText.isNotBlank()) textInto(card, "Vérification après clic : ${action.verifyText}", 12, Color.rgb(120, 210, 190))
        textInto(card, "Cliquer : ${action.clickText.ifBlank { "(le texte trouvé)" }}", 12, Color.LTGRAY)
        textInto(card, "Conditions alternatives : ${action.conditions.size}", 12, Color.rgb(180, 155, 255))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val edit = smallButton("Modifier")
        edit.setOnClickListener { editAction(action, index) }
        row.addView(edit, weightParams())
        val condition = smallButton("+ Condition")
        condition.setOnClickListener { editCondition(index) }
        row.addView(condition, weightParams())
        val delete = smallButton("Supprimer")
        delete.setOnClickListener {
            scenario = scenario.copy(actions = scenario.actions.toMutableList().also { it.removeAt(index) }); refresh()
        }
        row.addView(delete, weightParams())
        card.addView(row)
        val move = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val up = smallButton("↑")
        up.isEnabled = index > 0
        up.setOnClickListener { moveAction(index, index - 1) }
        move.addView(up, weightParams())
        val down = smallButton("↓")
        down.isEnabled = index < scenario.actions.lastIndex
        down.setOnClickListener { moveAction(index, index + 1) }
        move.addView(down, weightParams())
        card.addView(move)
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(card)
            val divider = View(this@MainActivity).apply { setBackgroundColor(Color.rgb(48, 58, 78)) }
            addView(divider, LinearLayout.LayoutParams(-1, dp(1)))
        }
        return wrapper
    }


    private fun editAction(existing: BotAction?, index: Int) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val typeLabel = TextView(this).apply {
            text = "TYPE D'ACTION"
            textSize = 12f
            setTextColor(Color.DKGRAY)
        }
        panel.addView(typeLabel)
        val type = Spinner(this)
        val choices = listOf("Rechercher un texte", "Retour Android")
        type.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, choices)
        type.setSelection(if (existing?.actionType == "QUETTA" || existing?.actionType == "BACK") 1 else 0)
        panel.addView(type, matchWrap())

        val title = field("Nom de l'action", existing?.title ?: ("Action " + (scenario.actions.size + 1)))
        val find = field("Texte principal à rechercher", existing?.findText ?: "")
        val click = field("Texte à cliquer (vide = texte trouvé)", existing?.clickText ?: "")
        val verify = field("Texte à vérifier après le clic (facultatif)", existing?.verifyText ?: "")
        val next = field("Action suivante (0 = automatique)", (existing?.nextActionNumber ?: 0).toString(), true)
        listOf(title, find, click, verify, next).forEach { panel.addView(it, matchWrap()); spaceInto(panel, 8) }
        val verifyHint = TextView(this).apply {
            text = "Après le clic, le bot attendra ce texte avant de valider la tâche. Laisse vide pour désactiver la vérification."
            textSize = 11f; setTextColor(Color.GRAY)
        }
        panel.addView(verifyHint, matchWrap())
        fun updateTypeFields() {
            val androidBack = type.selectedItemPosition == 1
            find.visibility = if (androidBack) View.GONE else View.VISIBLE
            click.visibility = if (androidBack) View.GONE else View.VISIBLE
            verify.visibility = if (androidBack) View.GONE else View.VISIBLE
            verifyHint.visibility = if (androidBack) View.GONE else View.VISIBLE
        }
        type.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) = updateTypeFields()
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        updateTypeFields()

        AlertDialog.Builder(this).setTitle(if (existing == null) "Nouvelle action" else "Modifier l'action")
            .setView(panel).setNegativeButton("Annuler", null)
            .setPositiveButton("Enregistrer") { _, _ ->
                val actionType = if (type.selectedItemPosition == 1) "BACK" else "TEXT"
                if (actionType == "TEXT" && find.text.toString().isBlank()) {
                    toast("Indique le texte à rechercher.")
                    return@setPositiveButton
                }
                val action = BotAction(
                    title.text.toString().ifBlank { if (actionType == "BACK") "Retour Android" else "Action" },
                    find.text.toString().trim(),
                    click.text.toString().trim(),
                    existing?.conditions ?: emptyList(),
                    next.text.toString().toIntOrNull() ?: 0,
                    actionType,
                    false,
                    verify.text.toString().trim()
                )
                val updated = scenario.actions.toMutableList()
                if (index >= 0) updated[index] = action else updated.add(action)
                scenario = scenario.copy(actions = updated)
                refresh()
            }.show()
    }

    private fun editCondition(actionIndex: Int) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), 0) }
        val whenText = field("SI ce texte apparaît", "")
        val clickText = field("ALORS cliquer sur (vide = texte trouvé)", "")
        val next = field("Action suivante (0 = suivante, -1 = relancer immédiatement)", "0", true)
        listOf(whenText, clickText, next).forEach { panel.addView(it, matchWrap()); spaceInto(panel, 8) }
        AlertDialog.Builder(this).setTitle("Ajouter une condition alternative")
            .setView(panel).setNegativeButton("Annuler", null)
            .setPositiveButton("Ajouter") { _, _ ->
                if (whenText.text.toString().isBlank()) { toast("Le texte de condition est obligatoire."); return@setPositiveButton }
                val actions = scenario.actions.toMutableList()
                val old = actions[actionIndex]
                actions[actionIndex] = old.copy(conditions = old.conditions + BotCondition(
                    whenText.text.toString().trim(), clickText.text.toString().trim(), next.text.toString().toIntOrNull() ?: 0
                ))
                scenario = scenario.copy(actions = actions); refresh()
            }.show()
    }

    private fun moveAction(from: Int, to: Int) {
        val items = scenario.actions.toMutableList()
        val item = items.removeAt(from); items.add(to, item)
        scenario = scenario.copy(actions = items); refresh()
    }

    private fun refresh() { save(); buildScreen() }
    private fun save() = ScenarioStore.save(this, scenario)

    private fun sendBotCommand(action: String) {
        sendBroadcast(Intent(action).setPackage(packageName))
    }

    private fun field(hintText: String, value: String, numeric: Boolean = false): EditText =
        EditText(this).apply {
            hint = hintText; setText(value); setSingleLine()
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            textSize = 14f
        }

    private fun button(label: String, color: Int = Color.rgb(91, 67, 157)) = Button(this).apply {
        text = label; setTextColor(Color.WHITE); setBackgroundTintList(android.content.res.ColorStateList.valueOf(color))
        isAllCaps = false
    }
    private fun smallButton(label: String) = Button(this).apply {
        text = label; textSize = 10f; isAllCaps = false
        setTextColor(Color.WHITE); setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(65, 75, 100)))
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) {
        root.addView(TextView(this).apply {
            text = value; textSize = size.toFloat(); setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }, matchWrap())
    }
    private fun textInto(parent: LinearLayout, value: String, size: Int, color: Int) {
        parent.addView(TextView(this).apply { text = value; textSize = size.toFloat(); setTextColor(color); setPadding(0, dp(3), 0, dp(3)) })
    }
    private fun space(size: Int) { root.addView(View(this), LinearLayout.LayoutParams(1, dp(size))) }
    private fun spaceInto(parent: LinearLayout, size: Int) { parent.addView(View(this), LinearLayout.LayoutParams(1, dp(size))) }
    private fun matchWrap() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) }
    private fun weightParams() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
