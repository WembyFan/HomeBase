package com.homebase.app.email

import com.homebase.app.data.Cycle
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** Works out how often something is charged from the dates its receipts or bills arrived. */
object Recurrence {

    private val CYCLE_DAYS = listOf(
        Cycle.WEEKLY to 7, Cycle.MONTHLY to 30, Cycle.TWO_MONTHLY to 61,
        Cycle.QUARTERLY to 91, Cycle.SIX_MONTHLY to 182, Cycle.YEARLY to 365,
    )

    /** The cycle matching the typical gap between [dates], or null with fewer than two or an irregular gap. */
    fun cycleOf(dates: List<LocalDate>): Cycle? {
        val gaps = dates.distinct().sorted().zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }.sorted()
        if (gaps.isEmpty()) return null
        val typical = gaps[gaps.size / 2]
        return CYCLE_DAYS.firstOrNull { (_, days) -> abs(typical - days) <= days * 0.15 }?.first
    }

    /** True when a whole cycle has gone by after the next one was due, so it has most likely stopped. */
    fun lapsed(last: LocalDate, cycle: Cycle, today: LocalDate): Boolean =
        cycle != Cycle.ONCE && cycle.after(cycle.after(last)).isBefore(today)
}
