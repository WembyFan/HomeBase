package com.homebase.app.email

import com.homebase.app.data.Cycle
import com.homebase.app.data.SuggestKind
import java.time.LocalDate

/**
 * Decides whether an email (or an email notification) is a bill, subscription, renewal, free trial
 * or delivery, and pulls out the name, amount and date. Rules only: nothing leaves the phone.
 */
object EmailClassifier {

    data class Email(
        val from: String,
        val subject: String,
        val body: String = "",
        val received: LocalDate,
        val markup: Markup.Facts? = null,
    )

    sealed interface Verdict

    data class Found(
        val kind: SuggestKind,
        val name: String,
        val amount: Double?,
        val date: LocalDate?,
        val cycle: Cycle,
        val dateGuessed: Boolean,
        /** The email itself says this repeats (a known subscription, "renews", "per month"…). */
        val recurring: Boolean,
    ) : Verdict

    data class Skipped(val reason: String) : Verdict

    private val I = setOf(RegexOption.IGNORE_CASE)

    private val SECURITY = Regex("""password|verif|security alert|sign-?in|log-?in|one-?time|\bcode\b|2fa|two-step|confirm your (email|account)|new device""", I)
    private val PROMO = Regex("""\d+\s?% off|\bsale\b|\bdeals?\b|\boffers?\b|discount|black friday|cyber monday|newsletter|webinar|get a quote|\bwin\b|competition|last chance|don'?t miss|save (up to )?[€£$]?\d|free (shipping|delivery)|new arrivals|recommended for you|you might like|come back|we miss you|\bsurvey\b|\breview\b|rate your""", I)
    private val STRONG = Regex("""bill is|invoice|renewal notice|trial (ends|will end)|amount due|direct debit|payment due|your receipt""", I)

    private val DELIVERED = Regex("""\b(has been|was|been|got) delivered\b|^delivered\b|\bdelivered:|parcel (was )?delivered|order delivered""", I)
    private val DELIVERY = Regex("""dispatched|\bshipped\b|on (its|the|their) way|out for delivery|arriving (today|tomorrow|on|soon)|is coming|track your (parcel|order|package|delivery)|ready for (delivery|collection)|order (has been )?sent|parcel (is )?(coming|due)|delivery (is )?(scheduled|due|update|today)|will be delivered|expected delivery""", I)
    private val TRIAL = Regex("""free trial|trial (ends|ending|will end|expires|is ending|period)|your trial""", I)
    private val RENEWAL = Regex("""renewal|due (for|to) renew|renew (your|now|by)|motor tax|\bnct\b|tv licen[cs]e|passport|driving licen[cs]e|policy (documents?|is due|expires|schedule)|insurance (policy|renewal|is due)|cover (ends|expires)""", I)
    private val BILL = Regex("""bill (is ready|is available|is now available|for)|your (latest |new |e-?)?bill\b|\be-?bill\b|\binvoice\b|statement is (ready|available)|amount due|payment (is )?due|direct debit|account statement|new statement""", I)
    private val SUBSCRIPTION = Regex("""subscription|membership|your plan\b|(will|to) renew|renews on|auto-?renew|recurring payment|receipt from (apple|google)|your (apple|google play) receipt|monthly (plan|payment)|payment (confirmation|received|successful)|thanks for your payment|your receipt|billing""", I)

    private val YEARLY = Regex("""annual|yearly|per year|/\s?year|12 months|a year\b|\byear plan""", I)
    private val QUARTERLY = Regex("""quarterly|every 3 months|3-month""", I)
    private val TWO_MONTHLY = Regex("""every (2|two) months|bi-?monthly""", I)
    private val WEEKLY = Regex("""weekly|per week|/\s?week""", I)
    private val RECURRING = Regex("""subscription|membership|renew|recurring|your plan\b|monthly|annual|yearly|weekly|per (week|month|year)|/\s?(mo|month|yr|year)\b|next (payment|bill|billing|charge)|billing (period|cycle)""", I)

    fun classify(e: Email): Found? = verdict(e) as? Found

    fun verdict(e: Email): Verdict {
        val subject = e.subject.trim()
        if (subject.isEmpty() && e.body.isBlank()) return Skipped("Empty")
        if (SECURITY.containsMatchIn(subject)) return Skipped("Security email")
        val brand = Brands.match(e.from + " " + subject)
        val markup = e.markup

        val kind = markup?.kind?.takeIf { it.isParcel } ?: kindOf(subject, brand) ?: markup?.kind
            ?: return Skipped("Not a bill, subscription, renewal, trial or delivery")
        if (!kind.isParcel && markup == null && PROMO.containsMatchIn(subject) && !STRONG.containsMatchIn(subject)) {
            return Skipped("Promotion")
        }

        val all = subject + "\n" + e.body
        val name = brand?.takeIf { it.kind != Brands.Kind.COURIER }?.name
            ?: markup?.name?.takeIf { it.isNotBlank() }
            ?: senderName(e.from)
        val cycle = when {
            kind == SuggestKind.RENEWAL -> Cycle.YEARLY
            WEEKLY.containsMatchIn(all) -> Cycle.WEEKLY
            QUARTERLY.containsMatchIn(all) -> Cycle.QUARTERLY
            TWO_MONTHLY.containsMatchIn(all) -> Cycle.TWO_MONTHLY
            YEARLY.containsMatchIn(all) -> Cycle.YEARLY
            brand != null && kind == SuggestKind.BILL -> brand.cycle
            else -> Cycle.MONTHLY
        }
        val amount = if (kind.isParcel) null else markup?.amount ?: Parse.amount(all)
        val stated = markup?.date ?: Parse.date(all, e.received, kind)
        val date = stated ?: when (kind) {
            SuggestKind.SUBSCRIPTION -> cycle.after(e.received)
            SuggestKind.BILL -> e.received.plusDays(14)
            SuggestKind.RENEWAL -> e.received.plusDays(21)
            SuggestKind.TRIAL -> e.received.plusDays(7)
            SuggestKind.DELIVERY, SuggestKind.DELIVERED -> null
        }
        val recurring = brand?.kind == Brands.Kind.SUBSCRIPTION || RECURRING.containsMatchIn(all)
        return Found(kind, name, amount, date, cycle, dateGuessed = stated == null && date != null, recurring = recurring)
    }

    private val SuggestKind.isParcel get() = this == SuggestKind.DELIVERY || this == SuggestKind.DELIVERED

    private fun kindOf(subject: String, brand: Brands.Brand?): SuggestKind? {
        if (DELIVERED.containsMatchIn(subject)) return SuggestKind.DELIVERED
        if (DELIVERY.containsMatchIn(subject)) return SuggestKind.DELIVERY
        if (TRIAL.containsMatchIn(subject)) return SuggestKind.TRIAL
        if (RENEWAL.containsMatchIn(subject) || (brand?.kind == Brands.Kind.INSURER && Regex("renew|policy|due", I).containsMatchIn(subject))) {
            return SuggestKind.RENEWAL
        }
        val bill = BILL.containsMatchIn(subject)
        val sub = SUBSCRIPTION.containsMatchIn(subject)
        return when {
            brand?.kind == Brands.Kind.SUBSCRIPTION && (bill || sub || Regex("receipt|payment|charged", I).containsMatchIn(subject)) -> SuggestKind.SUBSCRIPTION
            brand?.kind == Brands.Kind.BILLER && (bill || sub || Regex("payment|account|statement", I).containsMatchIn(subject)) -> SuggestKind.BILL
            bill -> SuggestKind.BILL
            sub -> SuggestKind.SUBSCRIPTION
            else -> null
        }
    }

    /** "Netflix <info@account.netflix.com>" → "Netflix"; "noreply@acme.ie" → "Acme". */
    fun senderName(from: String): String {
        val display = from.substringBefore("<").trim().trim('"', '\'').trim()
        val generic = Regex("""^(no.?reply|do.?not.?reply|info|notifications?|support|hello|team|billing|accounts?|customer.?service|orders?)$""", I)
        val cleaned = display.replace(Regex("""\s+via\s+.*$""", I), "").trim()
        if (cleaned.isNotEmpty() && !cleaned.contains("@") && !generic.matches(cleaned)) return cleaned
        val address = Regex("""[\w.+-]+@([\w-]+\.)+[\w-]+""").find(from)?.value ?: return cleaned.ifEmpty { "Unknown" }
        val parts = address.substringAfter("@").split(".")
        val skip = setOf("mail", "email", "e", "em", "info", "news", "account", "accounts", "notifications", "noreply", "co", "com", "ie", "uk", "net", "org")
        val main = parts.dropLast(1).lastOrNull { it !in skip } ?: parts.first()
        return main.replaceFirstChar { it.uppercase() }
    }
}
