package com.homebase.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

/** Holds the app's data in memory and saves it to one JSON file on every change. */
object HomeStore {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    private val state = MutableStateFlow(HomeData())
    val data: StateFlow<HomeData> = state

    private var appContext: Context? = null
    private val changeListeners = mutableListOf<(Context) -> Unit>()

    /** Called whenever data changes (e.g. to refresh the home-screen widget). */
    fun onChange(listener: (Context) -> Unit) {
        synchronized(this) { changeListeners += listener }
    }

    fun init(context: Context) {
        synchronized(this) {
            if (appContext != null) return
            appContext = context.applicationContext
            val f = file(context)
            val loaded = if (f.exists()) runCatching { json.decodeFromString<HomeData>(f.readText()) }.getOrNull() else null
            state.value = tidy(loaded ?: HomeData(), LocalDate.now())
        }
    }

    val current: HomeData get() = state.value

    fun update(change: (HomeData) -> HomeData) {
        val ctx: Context
        synchronized(this) {
            ctx = appContext ?: error("HomeStore.init not called")
            val before = state.value
            val after = change(before)
            if (after == before) return
            state.value = after
            save(ctx, after)
        }
        changeListeners.toList().forEach { runCatching { it(ctx) } }
    }

    /** Rolls auto-renewing payments past today on to their next date. Run at start-up and each morning. */
    fun rollForward(today: LocalDate = LocalDate.now()) = update { tidy(it, today) }

    fun tidy(d: HomeData, today: LocalDate): HomeData = d.copy(
        payments = d.payments.map { it.rolledForward(today) },
        // Delivered parcels drop off after two days.
        deliveries = d.deliveries.filter { !(it.delivered && it.seen.isBefore(today.minusDays(2))) && it.seen.isAfter(today.minusDays(30)) },
        seenEmail = d.seenEmail.takeLast(4000),
        bins = d.bins.map { b -> b.copy(moves = b.moves.filter { !(it.to ?: it.from).isBefore(today.minusDays(7)) }) },
    )

    fun exportJson(): String = json.encodeToString(HomeData.serializer(), current)

    /** Replaces everything with a backup. Throws if the text isn't a Home Base backup. */
    fun importJson(text: String) {
        val restored = json.decodeFromString<HomeData>(text)
        update { restored }
    }

    private fun file(context: Context) = File(context.filesDir, "home.json")

    private fun save(context: Context, d: HomeData) {
        val f = file(context)
        val tmp = File(f.parentFile, "home.json.tmp")
        tmp.writeText(json.encodeToString(HomeData.serializer(), d))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }
}
