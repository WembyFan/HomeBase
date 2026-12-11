package com.homebase.app.email

import com.homebase.app.data.SuggestKind
import com.homebase.app.web.JsonLd
import com.homebase.app.web.JsonLd.isType
import com.homebase.app.web.JsonLd.obj
import com.homebase.app.web.JsonLd.text
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/** Reads the schema.org details that larger senders put in invoice, order and delivery emails. */
object Markup {

    data class Facts(val kind: SuggestKind, val name: String?, val amount: Double?, val date: LocalDate?)

    private val NUMBER = Regex("""\d[\d.,\s]*""")

    fun read(html: String): Facts? = JsonLd.objects(html).firstNotNullOfOrNull(::factsOf)

    private fun factsOf(o: JsonObject): Facts? = when {
        o.isType("Invoice") -> Facts(
            kind = SuggestKind.BILL,
            name = o.obj("provider")?.text("name"),
            amount = o.obj("totalPaymentDue")?.let { it.text("price") ?: it.text("value") }?.let(::money),
            date = o.text("paymentDueDate")?.let(::isoDate),
        )
        o.isType("ParcelDelivery") -> Facts(
            kind = statusKind(o.obj("partOfOrder")?.text("orderStatus")) ?: SuggestKind.DELIVERY,
            name = o.obj("partOfOrder")?.obj("merchant")?.text("name") ?: o.obj("carrier")?.text("name"),
            amount = null,
            date = (o.text("expectedArrivalUntil") ?: o.text("expectedArrivalFrom"))?.let(::isoDate),
        )
        o.isType("Order") -> statusKind(o.text("orderStatus"))?.let { kind ->
            Facts(kind, (o.obj("merchant") ?: o.obj("seller"))?.text("name"), null, null)
        }
        else -> null
    }

    private fun statusKind(status: String?): SuggestKind? = when {
        status == null -> null
        status.endsWith("OrderDelivered") -> SuggestKind.DELIVERED
        status.endsWith("OrderInTransit") || status.endsWith("OrderPickupAvailable") -> SuggestKind.DELIVERY
        else -> null
    }

    private fun money(raw: String) = NUMBER.find(raw)?.value?.trim()?.let(Parse::number)

    private fun isoDate(raw: String) = runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
}
