package com.homebase.app.web

import com.homebase.app.data.Recipe
import com.homebase.app.email.Parse
import com.homebase.app.web.JsonLd.isType
import com.homebase.app.web.JsonLd.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration

/** Saves a recipe from its web page, using the schema.org Recipe details most recipe sites publish. */
object RecipeImport {

    class ImportError(message: String) : Exception(message)

    suspend fun fetch(url: String): Recipe = withContext(Dispatchers.IO) {
        parse(download(url), url) ?: throw ImportError("That page doesn't describe its recipe in a way Home Base can read. You can still type it in.")
    }

    fun parse(html: String, url: String): Recipe? {
        val r = JsonLd.objects(html).firstOrNull { it.isType("Recipe") } ?: return null
        return Recipe(
            name = clean(r.text("name") ?: return null),
            ingredients = lines(r["recipeIngredient"] ?: r["ingredients"]),
            steps = lines(r["recipeInstructions"]),
            time = duration(r.text("totalTime") ?: r.text("cookTime")),
            serves = serves(r["recipeYield"]),
            link = url,
        )
    }

    private fun download(url: String): String {
        val conn = runCatching { URL(url).openConnection() }.getOrNull() as? HttpURLConnection
            ?: throw ImportError("That doesn't look like a web link.")
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15; Mobile)")
        conn.setRequestProperty("Accept", "text/html")
        try {
            if (conn.responseCode !in 200..299) throw ImportError("The recipe page didn't load (error ${conn.responseCode}).")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            throw ImportError("Couldn't load the page. Check your connection and try again.")
        } finally {
            conn.disconnect()
        }
    }

    /** Text, a list of texts, HowToStep objects or HowToSection groups of them, as plain lines. */
    private fun lines(e: JsonElement?): List<String> = when (e) {
        null, JsonNull -> emptyList()
        is JsonPrimitive -> clean(e.content).lines().map(String::trim).filter(String::isNotEmpty)
        is JsonArray -> e.flatMap(::lines)
        is JsonObject -> if (e.isType("HowToSection")) lines(e["itemListElement"]) else lines(e["text"] ?: e["name"])
    }

    private fun clean(text: String) = Parse.stripHtml(text)

    /** "PT1H15M" → "1 hr 15 min". */
    private fun duration(iso: String?): String {
        val minutes = iso?.let { runCatching { Duration.parse(it).toMinutes() }.getOrNull() } ?: return ""
        return when {
            minutes <= 0 -> ""
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} hr"
            else -> "${minutes / 60} hr ${minutes % 60} min"
        }
    }

    /** "4", ["4", "4 servings"] or "Makes 12" → "Serves 4" / "Makes 12". */
    private fun serves(e: JsonElement?): String {
        val first = when (e) {
            is JsonArray -> e.firstOrNull() as? JsonPrimitive
            is JsonPrimitive -> e.takeUnless { it is JsonNull }
            else -> null
        }?.content?.trim().orEmpty()
        return if (first.toIntOrNull() != null) "Serves $first" else first
    }
}
