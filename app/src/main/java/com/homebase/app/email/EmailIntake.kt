package com.homebase.app.email

import com.homebase.app.data.Cycle
import com.homebase.app.data.Delivery
import com.homebase.app.data.HomeData
import com.homebase.app.data.SuggestKind
import com.homebase.app.data.Suggestion
import com.homebase.app.data.short
import java.time.LocalDate
import kotlin.math.abs

/** Turns a classified email into suggestions and delivery updates. Pure: it returns new data. */
object EmailIntake {

    class Result(val data: HomeData, val suggestion: Suggestion?, val outcome: String)

    /**
     * [receipts] are the dates of every email from the same sender found in this inbox scan, keyed by
     * lower-case name; they reveal how often something is charged and whether it has stopped.
     */
    fun apply(
        d: HomeData,
        key: String,
        email: EmailClassifier.Email,
        source: String,
        today: LocalDate,
        receipts: Map<String, List<LocalDate>> = emptyMap(),
    ): Result {
        if (key in d.seenEmail) return Result(d, null, "Already checked")
        val base = d.copy(seenEmail = d.seenEmail + key)
        val f = when (val v = EmailClassifier.verdict(email)) {
            is EmailClassifier.Skipped -> return Result(base, null, v.reason)
            is EmailClassifier.Found -> v
        }

        when (f.kind) {
            SuggestKind.DELIVERED -> {
                val updated = base.deliveries.map { if (!it.delivered && it.from.equals(f.name, true)) it.copy(delivered = true, seen = email.received) else it }
                return Result(base.copy(deliveries = updated), null, "Delivered: ${f.name}")
            }
            SuggestKind.DELIVERY -> {
                if (email.received.isBefore(today.minusDays(10))) return Result(base, null, "Old delivery email")
                val same = base.deliveries.firstOrNull { !it.delivered && it.from.equals(f.name, true) }
                val deliveries = if (same != null) {
                    base.deliveries.map { if (it.id == same.id) it.copy(title = email.subject, expected = f.date ?: it.expected) else it }
                } else {
                    base.deliveries + Delivery(from = f.name, title = email.subject.take(120), seen = email.received, expected = f.date)
                }
                return Result(base.copy(deliveries = deliveries), null, "On the way: ${f.name}")
            }
            else -> Unit
        }

        if (base.ignoredNames.any { it.equals(f.name, true) }) return Result(base, null, "On your Never list")

        var cycle = f.cycle
        var date = f.date
        var guessed = f.dateGuessed
        val history = receipts[f.name.lowercase()].orEmpty()
        if (history.isNotEmpty() && (f.kind == SuggestKind.SUBSCRIPTION || f.kind == SuggestKind.BILL)) {
            if (f.kind == SuggestKind.SUBSCRIPTION && history.size == 1 && !f.recurring) {
                return Result(base, null, "One-off purchase")
            }
            val last = history.max()
            Recurrence.cycleOf(history)?.let { found ->
                cycle = found
                if (guessed) date = found.after(last)
            }
            if (Recurrence.lapsed(last, cycle, today)) return Result(base, null, "Stopped: nothing since ${last.short()}")
        }

        if (date != null && date.isBefore(today)) {
            if (f.kind == SuggestKind.TRIAL || cycle == Cycle.ONCE) return Result(base, null, "Already over")
            while (date!!.isBefore(today)) date = cycle.after(date)
            guessed = true
        }

        val existing = base.payments.firstOrNull { it.name.equals(f.name, true) }
        val suggestion = if (existing != null) {
            val newAmount = f.amount?.takeIf { existing.amount == null || abs(it - existing.amount) > 0.009 }
            val newDate = date?.takeIf { !guessed && it != existing.nextDate }
            if (newAmount == null && newDate == null) return Result(base, null, "No change to ${existing.name}")
            Suggestion(
                kind = f.kind, name = existing.name, amount = newAmount ?: existing.amount, date = newDate ?: existing.nextDate,
                cycle = existing.cycle, subject = email.subject, from = email.from, found = today, source = source,
                updatesId = existing.id, previousAmount = existing.amount,
            )
        } else {
            Suggestion(
                kind = f.kind, name = f.name, amount = f.amount, date = date, cycle = cycle, dateGuessed = guessed,
                subject = email.subject, from = email.from, found = today, source = source,
            )
        }
        val others = base.suggestions.filterNot { it.name.equals(suggestion.name, true) }
        val outcome = if (existing != null) "Update suggested: ${existing.name}" else "Suggested ${f.kind.label.lowercase()}: ${f.name}"
        return Result(base.copy(suggestions = others + suggestion), suggestion, outcome)
    }
}
