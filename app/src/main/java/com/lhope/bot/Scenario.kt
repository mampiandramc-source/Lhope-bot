package com.lhope.bot

import org.json.JSONArray
import org.json.JSONObject

data class BotCondition(
    val whenText: String,
    val clickText: String = "",
    val nextActionNumber: Int = 0
)

data class BotAction(
    val title: String,
    val findText: String,
    val clickText: String = "",
    val conditions: List<BotCondition> = emptyList(),
    val nextActionNumber: Int = 0,
    val actionType: String = "TEXT",
    val countsTowardQuota: Boolean = false,
    val verifyText: String = ""
)

data class BotScenario(
    val actions: List<BotAction> = emptyList(),
    val loopEnabled: Boolean = false,
    val restartTrigger: String = "",
    val delayMs: Long = 1200L,
    val searchTimeoutMs: Long = 10000L,
    val quotaKeyword: String = "cible"
)

object ScenarioStore {
    private const val PREFS = "lhope_bot_scenario"
    private const val KEY = "scenario"

    fun load(context: android.content.Context): BotScenario {
        val raw = context.getSharedPreferences(PREFS, 0).getString(KEY, null) ?: return BotScenario()
        return runCatching {
            val root = JSONObject(raw)
            val actionsJson = root.optJSONArray("actions") ?: JSONArray()
            val actions = (0 until actionsJson.length()).map { i ->
                val item = actionsJson.getJSONObject(i)
                val conditionsJson = item.optJSONArray("conditions") ?: JSONArray()
                val conditions = (0 until conditionsJson.length()).map { j ->
                    val c = conditionsJson.getJSONObject(j)
                    BotCondition(c.optString("whenText"), c.optString("clickText"), c.optInt("nextActionNumber"))
                }
                BotAction(
                    item.optString("title"),
                    item.optString("findText"),
                    item.optString("clickText"),
                    conditions,
                    item.optInt("nextActionNumber"),
                    item.optString("actionType", "TEXT"),
                    item.optBoolean("countsTowardQuota", false),
                    item.optString("verifyText", "")
                )
            }
            BotScenario(
                actions,
                root.optBoolean("loopEnabled"),
                root.optString("restartTrigger"),
                root.optLong("delayMs", 1200L),
                root.optLong("searchTimeoutMs", 10000L),
                root.optString("quotaKeyword", "cible")
            )
        }.getOrDefault(BotScenario())
    }

    fun exportRaw(context: android.content.Context): String {
        return context.getSharedPreferences(PREFS, 0).getString(KEY, null) ?: JSONObject().put("actions", JSONArray()).toString()
    }

    fun importRaw(context: android.content.Context, raw: String) {
        val parsed = JSONObject(raw)
        require(parsed.has("actions") && parsed.optJSONArray("actions") != null) { "Format de paramètres invalide." }
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, parsed.toString()).apply()
    }

    fun save(context: android.content.Context, scenario: BotScenario) {
        val root = JSONObject()
        root.put("loopEnabled", scenario.loopEnabled)
        root.put("restartTrigger", scenario.restartTrigger)
        root.put("delayMs", scenario.delayMs)
        root.put("searchTimeoutMs", scenario.searchTimeoutMs)
        root.put("quotaKeyword", scenario.quotaKeyword)
        val actions = JSONArray()
        scenario.actions.forEach { action ->
            val item = JSONObject()
            item.put("title", action.title)
            item.put("findText", action.findText)
            item.put("clickText", action.clickText)
            item.put("nextActionNumber", action.nextActionNumber)
            item.put("actionType", action.actionType)
            item.put("countsTowardQuota", action.countsTowardQuota)
            item.put("verifyText", action.verifyText)
            val conditions = JSONArray()
            action.conditions.forEach { condition ->
                conditions.put(JSONObject().put("whenText", condition.whenText)
                    .put("clickText", condition.clickText)
                    .put("nextActionNumber", condition.nextActionNumber))
            }
            item.put("conditions", conditions)
            actions.put(item)
        }
        root.put("actions", actions)
        context.getSharedPreferences(PREFS, 0).edit().putString(KEY, root.toString()).apply()
    }
}
