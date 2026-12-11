package com.homebase.app

import com.homebase.app.data.Cycle
import com.homebase.app.data.HomeData
import com.homebase.app.data.SuggestKind
import com.homebase.app.email.EmailClassifier
import com.homebase.app.email.EmailClassifier.Email
import com.homebase.app.email.EmailIntake
import com.homebase.app.email.Markup
import com.homebase.app.email.Recurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ScanTest {
    private val day = LocalDate.of(2026, 12, 10)

    private val invoiceHtml = """
        <html><head><script type="application/ld+json">
        {"@context": "http://schema.org", "@type": "Invoice",
         "provider": {"@type": "Organization", "name": "Flogas"},
         "totalPaymentDue": {"@type": "PriceSpecification", "price": "€96.40"},
         "paymentDueDate": "2027-01-08T00:00:00Z"}
        </script></head><body>Your account summary. Previous balance €0.00</body></html>
    """.trimIndent()

    private val parcelHtml = """
        <script type="application/ld+json">[{"@context": "http://schema.org", "@type": "ParcelDelivery",
         "carrier": {"name": "DPD"}, "expectedArrivalUntil": "2026-12-12",
         "partOfOrder": {"@type": "Order", "orderStatus": "http://schema.org/OrderInTransit", "merchant": {"name": "Zalando"}}}]</script>
    """.trimIndent()

    @Test
    fun readsInvoiceMarkup() {
        val facts = Markup.read(invoiceHtml)!!
        assertEquals(SuggestKind.BILL, facts.kind)
        assertEquals(96.40, facts.amount!!, 0.001)
        assertEquals(LocalDate.of(2027, 1, 8), facts.date)

        // The markup beats the text: the subject alone says nothing and the body's only figure is €0.00.
        val f = EmailClassifier.classify(Email("Flogas <noreply@flogas.ie>", "Your account update", "Previous balance €0.00", day, facts))!!
        assertEquals(SuggestKind.BILL, f.kind)
        assertEquals(96.40, f.amount!!, 0.001)
        assertEquals(LocalDate.of(2027, 1, 8), f.date)
        assertEquals(false, f.dateGuessed)
    }

    @Test
    fun readsParcelMarkup() {
        val facts = Markup.read(parcelHtml)!!
        assertEquals(SuggestKind.DELIVERY, facts.kind)
        assertEquals("Zalando", facts.name)
        assertEquals(LocalDate.of(2026, 12, 12), facts.date)
        assertNull(Markup.read("<p>No markup</p>"))
        assertNull(Markup.read("""<script type="application/ld+json">{ not json</script>"""))
    }

    @Test
    fun cycleFromReceiptDates() {
        val monthly = listOf(LocalDate.of(2026, 9, 3), LocalDate.of(2026, 10, 3), LocalDate.of(2026, 11, 2), LocalDate.of(2026, 12, 3))
        assertEquals(Cycle.MONTHLY, Recurrence.cycleOf(monthly))
        assertEquals(Cycle.YEARLY, Recurrence.cycleOf(listOf(LocalDate.of(2025, 12, 1), LocalDate.of(2026, 11, 28))))
        assertEquals(Cycle.TWO_MONTHLY, Recurrence.cycleOf(listOf(LocalDate.of(2026, 6, 10), LocalDate.of(2026, 8, 11), LocalDate.of(2026, 10, 9))))
        assertNull(Recurrence.cycleOf(listOf(day)))
        assertNull(Recurrence.cycleOf(listOf(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 2, 20))))
    }

    @Test
    fun receiptsRefineCycleAndDate() {
        val dates = listOf(LocalDate.of(2026, 3, 15), LocalDate.of(2026, 6, 15), LocalDate.of(2026, 9, 15))
        val receipts = mapOf("acme cloud" to dates)
        val email = Email("Acme Cloud <billing@acmecloud.com>", "Your subscription receipt", "Total €30.00", dates.last())
        val s = EmailIntake.apply(HomeData(), "q", email, "inbox", day, receipts).suggestion!!
        assertEquals(Cycle.QUARTERLY, s.cycle)
        assertEquals(LocalDate.of(2026, 12, 15), s.date)
    }

    @Test
    fun oneOffAndStoppedChargesAreSkipped() {
        val shop = Email("Gadget Shop <orders@gadgetshop.ie>", "Your receipt from Gadget Shop", "Total €49.99", LocalDate.of(2026, 11, 20))
        val oneOff = EmailIntake.apply(HomeData(), "o", shop, "inbox", day, mapOf("gadget shop" to listOf(shop.received)))
        assertNull(oneOff.suggestion)
        assertEquals("One-off purchase", oneOff.outcome)

        val gym = Email("FitHub <hello@fithub.ie>", "Your membership payment receipt", "€35 per month", LocalDate.of(2026, 8, 1))
        val history = mapOf("fithub" to listOf(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 7, 1), LocalDate.of(2026, 8, 1)))
        val stopped = EmailIntake.apply(HomeData(), "g", gym, "inbox", day, history)
        assertNull(stopped.suggestion)
        assertEquals("Stopped: nothing since 1 Aug", stopped.outcome)
    }

    @Test
    fun skipsExplainWhy() {
        val promo = EmailClassifier.verdict(Email("Spotify <no-reply@spotify.com>", "50% off your Premium subscription: last chance!", "", day))
        assertEquals(EmailClassifier.Skipped("Promotion"), promo)
    }
}
