@file:UseSerializers(LocalDateSerializer::class)

package com.homebase.app.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDate
import java.util.UUID

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

fun newId(): String = UUID.randomUUID().toString().take(12)

/** Everything the app keeps. Saved as one JSON file; the Gmail app password is kept apart (see Secrets). */
@Serializable
data class HomeData(
    val payments: List<Payment> = emptyList(),
    val bins: List<Bin> = emptyList(),
    val chores: List<Chore> = emptyList(),
    val recipes: List<Recipe> = emptyList(),
    val shopping: List<ShopItem> = emptyList(),
    /** How many times each item (lower case) has been added to the shopping list, for the "usuals". */
    val shopCounts: Map<String, Int> = emptyMap(),
    val links: List<QuickLink> = emptyList(),
    val notes: String = "",
    val deliveries: List<Delivery> = emptyList(),
    val suggestions: List<Suggestion> = emptyList(),
    /** Emails already looked at (message ids / notification keys), so nothing is suggested twice. */
    val seenEmail: List<String> = emptyList(),
    /** Senders you said "don't suggest again" for. */
    val ignoredNames: List<String> = emptyList(),
    /** What recent inbox scans looked at and decided, oldest first. */
    val scanLog: List<ScanEntry> = emptyList(),
    val settings: Settings = Settings(),
)

@Serializable
enum class PayType(val label: String, val defaultRemindDays: Int) {
    SUBSCRIPTION("Subscription", 2),
    BILL("Bill", 3),
    RENEWAL("Renewal", 21),
    TRIAL("Free trial", 3),
}

@Serializable
enum class Cycle(val label: String, val months: Int, val weeks: Int = 0) {
    WEEKLY("Weekly", 0, 1),
    MONTHLY("Monthly", 1),
    TWO_MONTHLY("Every 2 months", 2),
    QUARTERLY("Quarterly", 3),
    SIX_MONTHLY("Every 6 months", 6),
    YEARLY("Yearly", 12),
    ONCE("Once", 0);

    /** How many times a month this comes round, for monthly totals. */
    val perMonth: Double
        get() = when {
            this == ONCE -> 0.0
            weeks > 0 -> 52.0 / 12.0 / weeks
            else -> 1.0 / months
        }

    fun after(day: LocalDate): LocalDate = if (weeks > 0) day.plusWeeks(weeks.toLong()) else day.plusMonths(months.toLong())
}

@Serializable
data class Payment(
    val id: String = newId(),
    val name: String,
    val type: PayType,
    val amount: Double? = null,
    val cycle: Cycle = Cycle.MONTHLY,
    val nextDate: LocalDate,
    val remindDays: Int = type.defaultRemindDays,
    val note: String = "",
    /** Day of the month it was first due, so Jan 31 → Feb 28 → Mar 31 doesn't drift. */
    val anchorDay: Int = nextDate.dayOfMonth,
    /** The amount before the last price change, and when it changed. */
    val previousAmount: Double? = null,
    val amountChanged: LocalDate? = null,
)

@Serializable
data class Bin(
    val id: String = newId(),
    val name: String,
    /** ARGB colour shown next to the bin. */
    val colour: Long = 0xFF607D8B,
    val everyWeeks: Int = 1,
    /** Any one collection date; the rest follow every [everyWeeks] weeks. */
    val firstDate: LocalDate,
    /** One-off changes, e.g. around Christmas. */
    val moves: List<BinMove> = emptyList(),
)

/** A collection on [from] moved to [to], or skipped when [to] is null. */
@Serializable
data class BinMove(val from: LocalDate, val to: LocalDate? = null)

@Serializable
enum class Every(val label: String) { DAYS("days"), WEEKS("weeks"), MONTHS("months") }

@Serializable
data class Chore(
    val id: String = newId(),
    val name: String,
    val every: Int = 1,
    val unit: Every = Every.WEEKS,
    val nextDue: LocalDate,
    val lastDone: LocalDate? = null,
)

@Serializable
data class Recipe(
    val id: String = newId(),
    val name: String,
    val ingredients: List<String> = emptyList(),
    val steps: List<String> = emptyList(),
    /** As the recipe page puts it, e.g. "1 hr 15 min" and "Serves 4". */
    val time: String = "",
    val serves: String = "",
    val link: String = "",
    val notes: String = "",
)

@Serializable
data class ShopItem(
    val id: String = newId(),
    val text: String,
    val aisle: String = Aisles.categorise(text),
    val done: Boolean = false,
)

@Serializable
data class QuickLink(val id: String = newId(), val label: String, val url: String)

@Serializable
data class Delivery(
    val id: String = newId(),
    val from: String,
    val title: String,
    val seen: LocalDate,
    val expected: LocalDate? = null,
    val delivered: Boolean = false,
)

@Serializable
enum class SuggestKind(val label: String) {
    SUBSCRIPTION("Subscription"),
    BILL("Bill"),
    RENEWAL("Renewal"),
    TRIAL("Free trial"),
    DELIVERY("Delivery"),
    DELIVERED("Delivered");

    val payType: PayType?
        get() = when (this) {
            SUBSCRIPTION -> PayType.SUBSCRIPTION
            BILL -> PayType.BILL
            RENEWAL -> PayType.RENEWAL
            TRIAL -> PayType.TRIAL
            else -> null
        }
}

/** Something found in an email, waiting for you to add or dismiss it. */
@Serializable
data class Suggestion(
    val id: String = newId(),
    val kind: SuggestKind,
    val name: String,
    val amount: Double? = null,
    val date: LocalDate? = null,
    val cycle: Cycle = Cycle.MONTHLY,
    /** True when no date was in the email and it was estimated (e.g. last receipt + 1 month). */
    val dateGuessed: Boolean = false,
    val subject: String = "",
    val from: String = "",
    val found: LocalDate,
    /** "notification" or "inbox". */
    val source: String,
    /** Set when this updates a payment you already have (new amount or date). */
    val updatesId: String? = null,
    /** For updates: the amount you have now. */
    val previousAmount: Double? = null,
)

@Serializable
data class ScanEntry(val received: LocalDate, val from: String, val subject: String, val outcome: String)

@Serializable
data class Settings(
    val place: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    /** Minutes after midnight for the morning summary. */
    val morningAt: Int = 9 * 60,
    /** Minutes after midnight for the "bins out tonight" reminder. */
    val binsAt: Int = 19 * 60,
    val currency: String = "€",
    val watchNotifications: Boolean = true,
    val gmailAddress: String = "",
    val scanDaily: Boolean = false,
    val lastScan: LocalDate? = null,
    /** Last day Gmail accepted the app password. */
    val gmailOkOn: LocalDate? = null,
    /** Day Gmail started refusing the app password; cleared when it works again. */
    val gmailRejectedOn: LocalDate? = null,
    val setupHidden: Boolean = false,
)
