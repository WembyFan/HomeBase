package com.homebase.app

import com.homebase.app.data.Bin
import com.homebase.app.data.Chore
import com.homebase.app.data.Every
import com.homebase.app.data.HomeData
import com.homebase.app.data.PayType
import com.homebase.app.data.Payment
import com.homebase.app.data.ShopItem
import com.homebase.app.data.addShopping
import com.homebase.app.data.doneOn
import com.homebase.app.data.morningLines
import com.homebase.app.data.moved
import com.homebase.app.data.nextOn
import com.homebase.app.data.priceChange
import com.homebase.app.data.shoppingText
import com.homebase.app.data.skipped
import com.homebase.app.data.usuals
import com.homebase.app.data.withAmount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class HouseholdTest {
    private val today = LocalDate.of(2026, 12, 11)

    @Test
    fun priceChangesAreRememberedForTwoMonths() {
        val netflix = Payment(name = "Netflix", type = PayType.SUBSCRIPTION, amount = 12.99, nextDate = today)
        val raised = netflix.withAmount(14.99, today)
        assertEquals(2.0, raised.priceChange(today)!!, 0.001)
        assertEquals(2.0, raised.priceChange(today.plusDays(60))!!, 0.001)
        assertNull(raised.priceChange(today.plusDays(61)))
        assertNull(netflix.withAmount(12.99, today).priceChange(today))
        assertNull(netflix.copy(amount = null).withAmount(9.99, today).priceChange(today))
    }

    @Test
    fun binCollectionsCanBeSkippedOrMoved() {
        val christmas = LocalDate.of(2026, 12, 25)
        val bin = Bin(name = "Recycling", everyWeeks = 2, firstDate = christmas)
        assertEquals(christmas, bin.nextOn(today))

        val moved = bin.moved(christmas, LocalDate.of(2026, 12, 28))
        assertEquals(LocalDate.of(2026, 12, 28), moved.nextOn(today))
        assertEquals(LocalDate.of(2027, 1, 8), moved.nextOn(LocalDate.of(2026, 12, 29)))

        val skipped = bin.moved(christmas, null)
        assertEquals(LocalDate.of(2027, 1, 8), skipped.nextOn(today))
    }

    @Test
    fun skippingAJobKeepsItsRhythm() {
        val bedding = Chore(name = "Bedding", every = 2, unit = Every.WEEKS, nextDue = today)
        assertEquals(today.plusWeeks(2), bedding.skipped().nextDue)
        assertNull(bedding.skipped().lastDone)
        assertEquals(today, bedding.doneOn(today).lastDone)
    }

    @Test
    fun usualsComeFromWhatYouAddOften() {
        var d = HomeData()
        repeat(3) { d = d.addShopping(listOf("Milk", "Bread")).copy(shopping = emptyList()) }
        d = d.addShopping(listOf("Birthday card", "Milk"))
        assertEquals(listOf("Bread"), d.usuals())
        assertEquals(4, d.shopCounts["milk"])
        assertEquals(1, d.addShopping(listOf("milk", "Eggs")).shopping.count { it.text.equals("milk", true) })
    }

    @Test
    fun shoppingListAsText() {
        val d = HomeData(shopping = listOf(ShopItem(text = "Bin bags"), ShopItem(text = "Milk"), ShopItem(text = "Apples"), ShopItem(text = "Done", done = true)))
        val text = d.shoppingText()
        assertTrue(text, text.startsWith("Shopping list"))
        assertTrue(text, text.indexOf("Apples") < text.indexOf("Milk") && text.indexOf("Milk") < text.indexOf("Bin bags"))
        assertTrue(text, "Done" !in text)
    }

    @Test
    fun trialEndingTomorrowGetsACancelReminder() {
        val trial = Payment(name = "Disney+", type = PayType.TRIAL, amount = 9.99, nextDate = today.plusDays(1))
        val lines = HomeData(payments = listOf(trial)).morningLines(today)
        assertEquals(listOf("Disney+ free trial ends tomorrow: cancel today if you don't want to pay"), lines)
    }
}
