package com.homebase.app.system

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Weather from Open-Meteo (free, no account). Only the town you choose is sent. */
object Weather {

    @Serializable
    data class Now(
        val place: String,
        val temp: Double,
        val high: Double,
        val low: Double,
        val rainChance: Int,
        val code: Int,
        val fetchedAt: Long,
        val tomorrowHigh: Double? = null,
        val tomorrowRain: Int? = null,
        val tomorrowCode: Int? = null,
    )

    data class Place(val name: String, val region: String, val country: String, val lat: Double, val lon: Double) {
        val label get() = listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun cached(context: Context): Now? = runCatching {
        json.decodeFromString(Now.serializer(), File(context.filesDir, "weather.json").readText())
    }.getOrNull()

    /** Refreshes if the cached forecast is older than 30 minutes. Returns the latest (or cached) weather. */
    suspend fun refresh(context: Context, place: String, lat: Double, lon: Double, force: Boolean = false): Now? = withContext(Dispatchers.IO) {
        val old = cached(context)
        if (!force && old != null && old.place == place && System.currentTimeMillis() - old.fetchedAt < 30 * 60 * 1000) return@withContext old
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weather_code" +
                "&timezone=auto&forecast_days=2"
            val root = json.parseToJsonElement(get(url)).jsonObject
            val current = root["current"]!!.jsonObject
            val daily = root["daily"]!!.jsonObject
            fun d(key: String, i: Int) = (daily[key] as JsonArray)[i].jsonPrimitive
            val now = Now(
                place = place,
                temp = current["temperature_2m"]!!.jsonPrimitive.doubleOrNull ?: 0.0,
                high = d("temperature_2m_max", 0).doubleOrNull ?: 0.0,
                low = d("temperature_2m_min", 0).doubleOrNull ?: 0.0,
                rainChance = d("precipitation_probability_max", 0).intOrNull ?: 0,
                code = current["weather_code"]!!.jsonPrimitive.intOrNull ?: 0,
                fetchedAt = System.currentTimeMillis(),
                tomorrowHigh = d("temperature_2m_max", 1).doubleOrNull,
                tomorrowRain = d("precipitation_probability_max", 1).intOrNull,
                tomorrowCode = d("weather_code", 1).intOrNull,
            )
            File(context.filesDir, "weather.json").writeText(json.encodeToString(Now.serializer(), now))
            now
        }.getOrElse { old }
    }

    /** Looks up towns by name for the Settings screen. */
    suspend fun search(name: String): List<Place> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(name.trim(), "UTF-8")
        val root = json.parseToJsonElement(get("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=6&language=en&format=json")).jsonObject
        val results = root["results"]?.jsonArray ?: return@withContext emptyList()
        results.map { it.jsonObject }.map { r: JsonObject ->
            Place(
                name = r["name"]?.jsonPrimitive?.content.orEmpty(),
                region = r["admin1"]?.jsonPrimitive?.content.orEmpty(),
                country = r["country"]?.jsonPrimitive?.content.orEmpty(),
                lat = r["latitude"]!!.jsonPrimitive.doubleOrNull ?: 0.0,
                lon = r["longitude"]!!.jsonPrimitive.doubleOrNull ?: 0.0,
            )
        }
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "HomeBase-Android")
        try {
            if (c.responseCode !in 200..299) error("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    fun describe(code: Int): Pair<String, String> = when (code) {
        0 -> "☀️" to "Clear"
        1, 2 -> "🌤️" to "Partly cloudy"
        3 -> "☁️" to "Cloudy"
        45, 48 -> "🌫️" to "Fog"
        in 51..57 -> "🌦️" to "Drizzle"
        in 61..67 -> "🌧️" to "Rain"
        in 71..77 -> "🌨️" to "Snow"
        in 80..82 -> "🌧️" to "Showers"
        85, 86 -> "🌨️" to "Snow showers"
        in 95..99 -> "⛈️" to "Thunder"
        else -> "🌡️" to "—"
    }
}
