package com.homebase.app.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

// ---------- Payments ----------

/** The next due date after this one, keeping the original day of the month where it exists. */
fun Payment.advanced(): Payment {
    if (cycle == Cycle.ONCE) return this
    var next = cycle.after(nextDate)
    if (cycle.weeks == 0) next = next.withDayOfMonth(minOf(anchorDay, next.lengthOfMonth()))
    return copy(nextDate = next)
}

/** Sets a new amount, remembering the old one when the price changed. */
fun Payment.withAmount(newAmount: Double?, today: LocalDate): Payment {
    val old = amount
    return if (old != null && newAmount != null && abs(newAmount - old) >= 0.005) {
        copy(amount = newAmount, previousAmount = old, amountChanged = today)
    } else {
        copy(amount = newAmount)
    }
}

/** How much the price went up (or down, if negative) in the last [days] days, or null if it didn't change. */
fun Payment.priceChange(today: LocalDate, days: Long = 60): Double? {
    val old = previousAmount ?: return null
    val now = amount ?: return null
    return if (amountChanged != null && !amountChanged.isBefore(today.minusDays(days))) now - old else null
}

/** Subscriptions and renewals renew by themselves; bills and trials wait for you. */
val Payment.rollsOnItsOwn: Boolean
    get() = (type == PayType.SUBSCRIPTION || type == PayType.RENEWAL) && cycle != Cycle.ONCE

/** Moves auto-renewing items whose date has passed on to their next date. */
fun Payment.rolledForward(today: LocalDate): Payment {
    if (!rollsOnItsOwn) return this
    var p = this
    var guard = 0
    while (p.nextDate.isBefore(today) && guard++ < 1000) p = p.advanced()
    return p
}

fun List<Payment>.monthlyTotal(type: PayType): Double =
    filter { it.type == type }.sumOf { (it.amount ?: 0.0) * it.cycle.perMonth }

fun List<Payment>.yearlyTotal(): Double =
    filter { it.type != PayType.TRIAL }.sumOf { (it.amount ?: 0.0) * it.cycle.perMonth * 12 }

// ---------- Bins ----------

private fun Bin.scheduledOn(from: LocalDate): LocalDate {
    if (!firstDate.isBefore(from)) return firstDate
    val period = 7L * everyWeeks.coerceAtLeast(1)
    val days = ChronoUnit.DAYS.between(firstDate, from)
    val steps = (days + period - 1) / period
    return firstDate.plusDays(steps * period)
}

/** The first collection on or after [from], allowing for skipped and moved collections. */
fun Bin.nextOn(from: LocalDate): LocalDate {
    var day = scheduledOn(from)
    while (moves.any { it.from == day }) day = scheduledOn(day.plusDays(1))
    val moved = moves.mapNotNull { it.to }.filter { !it.isBefore(from) }.minOrNull()
    return if (moved != null && moved.isBefore(day)) moved else day
}

/** Skips the collection on [day], or moves it to [to]. */
fun Bin.moved(day: LocalDate, to: LocalDate?): Bin = copy(moves = moves.filterNot { it.from == day } + BinMove(day, to))

fun List<Bin>.collectedOn(date: LocalDate): List<Bin> = filter { it.nextOn(date) == date }

/** The next day any bin goes, and which bins. */
fun List<Bin>.nextCollection(from: LocalDate): Pair<LocalDate, List<Bin>>? {
    if (isEmpty()) return null
    val day = minOf { it.nextOn(from) }
    return day to collectedOn(day)
}

// ---------- Chores ----------

private fun Chore.after(day: LocalDate): LocalDate = when (unit) {
    Every.DAYS -> day.plusDays(every.toLong())
    Every.WEEKS -> day.plusWeeks(every.toLong())
    Every.MONTHS -> day.plusMonths(every.toLong())
}

fun Chore.doneOn(day: LocalDate): Chore = copy(lastDone = day, nextDue = after(day))

/** Not doing it this time: the next one is a full interval after this due date. */
fun Chore.skipped(): Chore = copy(nextDue = after(nextDue))

val Chore.everyLabel: String
    get() = if (every == 1) "every ${unit.label.removeSuffix("s")}" else "every $every ${unit.label}"

// ---------- Shopping ----------

/** The [items] not already waiting on the shopping list. */
fun HomeData.notOnList(items: List<String>): List<String> {
    val onList = shopping.filter { !it.done }.map { it.text.trim().lowercase() }.toMutableSet()
    return items.map(String::trim).filter { it.isNotEmpty() && onList.add(it.lowercase()) }
}

/** Adds the [items] not already on the list, counting them towards your usuals. */
fun HomeData.addShopping(items: List<String>): HomeData {
    val add = notOnList(items)
    val counts = shopCounts.toMutableMap()
    add.forEach { counts.merge(it.lowercase(), 1, Int::plus) }
    return copy(shopping = shopping + add.map { ShopItem(text = it) }, shopCounts = counts)
}

/** Things you've added at least twice that aren't on the list now, most often first. */
fun HomeData.usuals(limit: Int = 10): List<String> {
    val onList = shopping.filter { !it.done }.map { it.text.trim().lowercase() }.toSet()
    return shopCounts.filter { (item, count) -> count >= 2 && item !in onList }
        .entries.sortedByDescending { it.value }.take(limit)
        .map { it.key.replaceFirstChar(Char::uppercase) }
}

/** The list as plain text by aisle, for sending to someone. */
fun HomeData.shoppingText(): String = shopping.filter { !it.done }
    .groupBy { it.aisle }.entries.sortedBy { Aisles.ORDER.indexOf(it.key) }
    .joinToString("\n\n", prefix = "Shopping list\n\n") { (aisle, items) -> aisle + "\n" + items.joinToString("\n") { "• ${it.text}" } }

// ---------- Upcoming and reminders ----------

data class Upcoming(val date: LocalDate, val title: String, val detail: String, val overdue: Boolean = false)

/** What's coming up in the next [days] days (plus anything overdue), soonest first. */
fun HomeData.upcoming(today: LocalDate, days: Long = 14): List<Upcoming> {
    val until = today.plusDays(days)
    val out = mutableListOf<Upcoming>()
    for (p in payments) {
        val d = p.nextDate
        if (d.isAfter(until)) continue
        val overdue = d.isBefore(today)
        if (overdue && p.rollsOnItsOwn) continue
        val verb = when (p.type) {
            PayType.SUBSCRIPTION -> "renews"
            PayType.BILL -> "due"
            PayType.RENEWAL -> "renewal"
            PayType.TRIAL -> "trial ends"
        }
        val amount = p.amount?.let { " · ${money(it, settings.currency)}" } ?: ""
        out += Upcoming(d, p.name, "$verb ${d.friendly(today)}$amount", overdue)
    }
    for (c in chores) {
        if (c.nextDue.isAfter(until)) continue
        out += Upcoming(c.nextDue, c.name, if (c.nextDue.isBefore(today)) "overdue" else "due ${c.nextDue.friendly(today)}", c.nextDue.isBefore(today))
    }
    return out.sortedBy { it.date }
}

/** Lines for the morning notification: reminders that fall today. */
fun HomeData.morningLines(today: LocalDate): List<String> {
    val lines = mutableListOf<String>()
    for (p in payments) {
        val amount = p.amount?.let { " (${money(it, settings.currency)})" } ?: ""
        val daysLeft = ChronoUnit.DAYS.between(today, p.nextDate)
        when {
            p.type == PayType.TRIAL && daysLeft == 1L -> lines += "${p.name} free trial ends tomorrow: cancel today if you don't want to pay"
            daysLeft == 0L -> lines += when (p.type) {
                PayType.SUBSCRIPTION -> "${p.name} renews today$amount"
                PayType.BILL -> "${p.name} bill due today$amount"
                PayType.RENEWAL -> "${p.name} renewal due today$amount"
                PayType.TRIAL -> "${p.name} free trial ends today: cancel it if you don't want it"
            }
            p.remindDays > 0 && daysLeft == p.remindDays.toLong() -> lines += when (p.type) {
                PayType.SUBSCRIPTION -> "${p.name} renews ${p.nextDate.friendly(today)}$amount"
                PayType.BILL -> "${p.name} bill due ${p.nextDate.friendly(today)}$amount"
                PayType.RENEWAL -> "${p.name} renewal due ${p.nextDate.friendly(today)}$amount: time to compare quotes"
                PayType.TRIAL -> "${p.name} free trial ends ${p.nextDate.friendly(today)}$amount"
            }
            daysLeft < 0 && p.type == PayType.BILL -> lines += "${p.name} bill was due ${p.nextDate.friendly(today)}: mark it paid when it is"
        }
    }
    for (c in chores) {
        if (c.nextDue == today) lines += "${c.name} is due today"
        else if (c.nextDue.isBefore(today)) lines += "${c.name} is overdue (${c.nextDue.friendly(today)})"
    }
    return lines
}

// ---------- Formatting ----------

fun money(amount: Double, currency: String = "€"): String =
    if (abs(amount - Math.round(amount)) < 0.005) "$currency${"%,d".format(Locale.ROOT, Math.round(amount))}" else "$currency${"%,.2f".format(Locale.ROOT, amount)}"

private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

/** "today", "tomorrow", "Friday", "3 days ago", "12 Jan"... */
fun LocalDate.friendly(today: LocalDate): String {
    val d = ChronoUnit.DAYS.between(today, this)
    return when {
        d == 0L -> "today"
        d == 1L -> "tomorrow"
        d == -1L -> "yesterday"
        d in 2L..6L -> "on " + dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        d in -6L..-2L -> "${-d} days ago"
        year == today.year -> "on " + format(DAY_MONTH)
        else -> "on " + format(DAY_MONTH_YEAR)
    }
}

fun LocalDate.short(): String = format(DAY_MONTH)

fun LocalDate.dayName(): String = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

fun minutesLabel(minutes: Int): String = "%02d:%02d".format(Locale.ROOT, minutes / 60, minutes % 60)
