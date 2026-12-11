package com.homebase.app

import com.homebase.app.data.Cycle
import com.homebase.app.data.HomeData
import com.homebase.app.data.PayType
import com.homebase.app.data.Payment
import com.homebase.app.data.SuggestKind
import com.homebase.app.email.EmailClassifier
import com.homebase.app.email.EmailClassifier.Email
import com.homebase.app.email.EmailIntake
import com.homebase.app.email.Parse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EmailTest {
    private val day = LocalDate.of(2026, 12, 10)

    private fun classify(from: String, subject: String, body: String = "") = EmailClassifier.classify(Email(from, subject, body, day))

    @Test
    fun amounts() {
        assertEquals(84.20, Parse.amount("Your bill of €84.20 is ready")!!, 0.001)
        assertEquals(1234.56, Parse.amount("Total: €1,234.56")!!, 0.001)
        assertEquals(12.99, Parse.amount("Price 12,99 €")!!, 0.001)
        assertEquals(640.0, Parse.amount("Save €50 today! Your renewal premium is €640")!!, 0.001)
        assertNull(Parse.amount("No money here"))
    }

    @Test
    fun dates() {
        assertEquals(LocalDate.of(2027, 1, 12), Parse.date("Amount due by 12 January 2027", day))
        assertEquals(LocalDate.of(2026, 12, 24), Parse.date("Your plan renews on Dec 24", day))
        assertEquals(LocalDate.of(2027, 1, 5), Parse.date("Direct debit will be taken on or after 05/01/2027", day))
        // Past statement periods are ignored in favour of the due date.
        assertEquals(LocalDate.of(2026, 12, 28), Parse.date("Billing period 1 Oct - 30 Nov. Payment due 28th December", day))
        assertEquals(LocalDate.of(2027, 1, 3), Parse.date("Your cover ends on 3 Jan", day))
    }

    @Test
    fun stripsHtml() {
        val text = Parse.stripHtml("<html><style>p{}</style><p>Total&nbsp;due:</p><b>&euro;45.10</b><br>Thanks &amp; bye</html>")
        assertTrue(text, "Total due:" in text && "€45.10" in text && "Thanks & bye" in text)
    }

    @Test
    fun utilityBill() {
        val f = classify("Electric Ireland <noreply@electricireland.ie>", "Your bill is ready", "Amount due €84.20. Due date 12/01/2027.")!!
        assertEquals(SuggestKind.BILL, f.kind)
        assertEquals("Electric Ireland", f.name)
        assertEquals(84.20, f.amount!!, 0.001)
        assertEquals(LocalDate.of(2027, 1, 12), f.date)
        assertEquals(Cycle.TWO_MONTHLY, f.cycle)
    }

    @Test
    fun subscriptionReceiptGuessesNextMonth() {
        val f = classify("Netflix <info@account.netflix.com>", "Your Netflix payment receipt", "You were charged €12.99 for the Standard plan.")!!
        assertEquals(SuggestKind.SUBSCRIPTION, f.kind)
        assertEquals("Netflix", f.name)
        assertEquals(12.99, f.amount!!, 0.001)
        assertEquals(day.plusMonths(1), f.date)
        assertTrue(f.dateGuessed)
    }

    @Test
    fun yearlySubscription() {
        val f = classify("Apple <no_reply@email.apple.com>", "Your subscription is renewing", "Your annual plan renews on 2 February 2027 for €29.99")!!
        assertEquals(SuggestKind.SUBSCRIPTION, f.kind)
        assertEquals(Cycle.YEARLY, f.cycle)
        assertEquals(LocalDate.of(2027, 2, 2), f.date)
    }

    @Test
    fun insuranceRenewal() {
        val f = classify("Aviva Insurance <docs@aviva.ie>", "Your car insurance renewal", "Your policy renews on 3 January 2027. Your renewal premium is €612.40")!!
        assertEquals(SuggestKind.RENEWAL, f.kind)
        assertEquals("Aviva", f.name)
        assertEquals(612.40, f.amount!!, 0.001)
        assertEquals(LocalDate.of(2027, 1, 3), f.date)
        assertEquals(Cycle.YEARLY, f.cycle)
    }

    @Test
    fun freeTrial() {
        val f = classify("Disney+ <disneyplus@mail.disneyplus.com>", "Your free trial ends soon", "Your trial ends on 17 December. After that it's €9.99/month.")!!
        assertEquals(SuggestKind.TRIAL, f.kind)
        assertEquals(LocalDate.of(2026, 12, 17), f.date)
    }

    @Test
    fun deliveries() {
        val shipped = classify("Argos <orders@argos.ie>", "Your order has been dispatched", "Arriving tomorrow")!!
        assertEquals(SuggestKind.DELIVERY, shipped.kind)
        assertEquals("Argos", shipped.name)
        assertEquals(day.plusDays(1), shipped.date)
        assertEquals(SuggestKind.DELIVERED, classify("Argos <orders@argos.ie>", "Your parcel was delivered")!!.kind)
    }

    @Test
    fun ignoresPromosAndSecurity() {
        assertNull(classify("Spotify <no-reply@spotify.com>", "50% off Premium for 3 months: last chance!"))
        assertNull(classify("Google <no-reply@accounts.google.com>", "Security alert: new sign-in"))
        assertNull(classify("Netflix <info@netflix.com>", "New arrivals this week"))
        assertNull(classify("Friend <friend@gmail.com>", "Dinner on Friday?"))
        // A strong bill word wins over the promo filter.
        assertNotNull(classify("Vodafone <bill@vodafone.ie>", "Your invoice is ready: save with our new offers"))
    }

    @Test
    fun notificationStyleSender() {
        // Notifications give only the display name, no address.
        val f = classify("Bord Gáis Energy", "Your latest bill", "Hi, your bill for €132.10 is now available")!!
        assertEquals(SuggestKind.BILL, f.kind)
        assertEquals("Bord Gáis Energy", f.name)
        assertEquals("Acme", EmailClassifier.senderName("noreply@mail.acme.ie"))
        assertEquals("Ryanair", EmailClassifier.senderName("\"Ryanair\" <noreply@ryanair.com>"))
    }

    @Test
    fun intakeSuggestsOnceAndOffersUpdates() {
        val email = Email("Electric Ireland <noreply@electricireland.ie>", "Your bill is ready", "Amount due €84.20 by 12 January 2027", day)
        val r1 = EmailIntake.apply(HomeData(), "k1", email, "inbox", day)
        assertEquals(1, r1.data.suggestions.size)
        // The same email again does nothing.
        val r2 = EmailIntake.apply(r1.data, "k1", email, "inbox", day)
        assertNull(r2.suggestion)
        // Once it's added, a new bill with a different amount becomes an "update" suggestion.
        val added = r1.data.copy(
            suggestions = emptyList(),
            payments = listOf(Payment(name = "Electric Ireland", type = PayType.BILL, amount = 84.20, cycle = Cycle.TWO_MONTHLY, nextDate = LocalDate.of(2027, 1, 12))),
        )
        val next = Email("Electric Ireland <noreply@electricireland.ie>", "Your bill is ready", "Amount due €91.05 by 14 March 2027", day)
        val r3 = EmailIntake.apply(added, "k2", next, "notification", day)
        assertEquals(added.payments[0].id, r3.suggestion!!.updatesId)
        assertEquals(91.05, r3.suggestion!!.amount!!, 0.001)
        assertEquals(LocalDate.of(2027, 3, 14), r3.suggestion!!.date)
    }

    @Test
    fun intakeTracksDeliveriesAndRollsOldDates() {
        var d = EmailIntake.apply(HomeData(), "a", Email("Argos <o@argos.ie>", "Your order has been dispatched", "", day), "notification", day).data
        assertEquals(1, d.deliveries.size)
        d = EmailIntake.apply(d, "b", Email("Argos <o@argos.ie>", "Your parcel was delivered", "", day), "notification", day).data
        assertTrue(d.deliveries.single().delivered)

        // A receipt from March: the suggestion is moved on to the next renewal after today.
        val old = Email("Spotify <no-reply@spotify.com>", "Your Spotify Premium receipt", "Total €11.99", LocalDate.of(2026, 3, 4))
        val s = EmailIntake.apply(HomeData(), "c", old, "inbox", day).suggestion!!
        assertEquals(LocalDate.of(2027, 1, 4), s.date)
        assertTrue(s.dateGuessed)

        // Ignored names are never suggested.
        val ignored = HomeData(ignoredNames = listOf("spotify"))
        assertNull(EmailIntake.apply(ignored, "d", old, "inbox", day).suggestion)
    }
}
