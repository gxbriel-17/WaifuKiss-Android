package dev.gxbriel.lite

import android.content.Context
import org.json.JSONObject

data class Catalog(val title: String, val subtitle: String, val accent: Long,
                   val allowPlaceholders: Boolean, val characters: List<Character>) {
    companion object {
        fun load(context: Context): Catalog {
            val root = JSONObject(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
            val allowPlaceholders = root.optBoolean("allowPlaceholders", false)
            val chars = root.getJSONArray("characters")
            val list = List(chars.length()) { index ->
                val item = chars.getJSONObject(index)
                val stages = item.getJSONArray("stages")
                val template = if (item.has("hpTemplate")) item.getString("hpTemplate") else null
                val explicitGoals = List(stages.length()) { i ->
                    val stage = stages.getJSONObject(i)
                    if (stage.has("goal")) {
                        require(!stage.isNull("goal")) { "Stage ${i + 1} has null HP goal" }
                        stage.getInt("goal")
                    } else null
                }
                val goals = HpTemplates.resolve(template, explicitGoals)
                Character(item.getString("id"), item.getString("name"), item.optString("subtitle"),
                    parseColor(item.getString("color")), List(stages.length()) { i ->
                        val stage = stages.getJSONObject(i)
                        val art = stage.optString("art").takeIf { it.isNotBlank() }
                        require(allowPlaceholders || art != null) { "Missing stage artwork" }
                        if (art != null) {
                            require(art.matches(Regex("[a-zA-Z0-9_/-]+\\.(webp|jpg|png)")))
                            require(art.split('/').none { it.isBlank() || it == "." || it == ".." })
                            context.assets.open(art).close()
                        }
                        Stage(stage.getString("title"), goals[i], art)
                    })
            }
            require(list.isNotEmpty() && list.distinctBy { it.id }.size == list.size)
            val catalog = Catalog(root.getString("title"), root.getString("subtitle"),
                parseColor(root.getString("accent")), allowPlaceholders, list)
            return if (root.optInt("hpProgressionVersion", 0) == 2)
                HpProgressMigration.apply(context, catalog) else catalog
        }
        private fun parseColor(value: String): Long {
            require(value.matches(Regex("#[0-9a-fA-F]{6}")))
            return 0xFF000000L or value.substring(1).toLong(16)
        }
    }
}
