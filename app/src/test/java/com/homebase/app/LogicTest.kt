package com.homebase.app

import com.homebase.app.data.Aisles
import com.homebase.app.data.Bin
import com.homebase.app.data.Chore
import com.homebase.app.data.Cycle
import com.homebase.app.data.Every
import com.homebase.app.data.HomeData
import com.homebase.app.data.HomeStore
import com.homebase.app.data.PayType
import com.homebase.app.data.Payment
import com.homebase.app.data.Recipe
import com.homebase.app.data.ShopItem
import com.homebase.app.data.advanced
import com.homebase.app.data.collectedOn
import com.homebase.app.data.doneOn
import com.homebase.app.data.notOnList
import com.homebase.app.data.monthlyTotal
import com.homebase.app.data.morningLines
import com.homebase.app.data.nextCollection
import com.homebase.app.data.nextOn
import com.homebase.app.data.rolledForward
import com.homebase.app.data.upcoming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    private val today = LocalDate.of(2026, 12, 10) // a Thursday

    @Test
    fun monthlyPaymentsKeepTheirDay() {
        var p = Payment(name = "Gym", type = PayType.SUBSCRIPTION, cycle = Cycle.MONTHLY, nextDate = LocalDate.of(2027, 1, 31))
        p = p.advanced(); assertEquals(LocalDate.of(2027, 2, 28), p.nextDate)
        p = p.advanced(); assertEquals(LocalDate.of(2027, 3, 31), p.nextDate)
    }

    @Test
    fun subscriptionsRollForwardButBillsWait() {
        val sub = Payment(name = "Netflix", type = PayType.SUBSCRIPTION, nextDate = LocalDate.of(2026, 10, 5))
        assertEquals(LocalDate.of(2027, 1, 5), sub.rolledForward(today).nextDate)
        val bill = Payment(name = "Electric", type = PayType.BILL, cycle = Cycle.TWO_MONTHLY, nextDate = LocalDate.of(2026, 12, 1))
        assertEquals(bill.nextDate, bill.rolledForward(today).nextDate)
    }

    @Test
    fun monthlyTotals() {
        val list = listOf(
            Payment(name = "A", type = PayType.SUBSCRIPTION, amount = 12.0, cycle = Cycle.MONTHLY, nextDate = today),
            Payment(name = "B", type = PayType.SUBSCRIPTION, amount = 120.0, cycle = Cycle.YEARLY, nextDate = today),
        )
        assertEquals(22.0, list.monthlyTotal(PayType.SUBSCRIPTION), 0.001)
    }

    @Test
    fun binsAlternate() {
        val general = Bin(name = "General", everyWeeks = 2, firstDate = LocalDate.of(2026, 11, 27)) // Fridays
        val recycling = Bin(name = "Recycling", everyWeeks = 2, firstDate = LocalDate.of(2026, 12, 4))
        assertEquals(LocalDate.of(2026, 12, 11), general.nextOn(today))
        assertEquals(LocalDate.of(2026, 12, 18), recycling.nextOn(today))
        val bins = listOf(general, recycling)
        assertEquals(listOf("General"), bins.collectedOn(LocalDate.of(2026, 12, 11)).map { it.name })
        val (day, which) = bins.nextCollection(today)!!
        assertEquals(LocalDate.of(2026, 12, 11), day)
        assertEquals("General", which.single().name)
        // A first date in the future is itself the next collection.
        assertEquals(LocalDate.of(2027, 1, 2), Bin(name = "Glass", everyWeeks = 4, firstDate = LocalDate.of(2027, 1, 2)).nextOn(today))
    }

    @Test
    fun choresMoveOnWhenDone() {
        val c = Chore(name = "Bedding", every = 2, unit = Every.WEEKS, nextDue = today.minusDays(3))
        val done = c.doneOn(today)
        assertEquals(today.plusWeeks(2), done.nextDue)
        assertEquals(today, done.lastDone)
    }

    @Test
    fun morningSummaryUsesRemindDays() {
        val d = HomeData(
            payments = listOf(
                Payment(name = "Car insurance", type = PayType.RENEWAL, amount = 640.0, cycle = Cycle.YEARLY, nextDate = today.plusDays(21)),
                Payment(name = "Netflix", type = PayType.SUBSCRIPTION, amount = 12.99, nextDate = today.plusDays(5)),
                Payment(name = "Disney+ trial", type = PayType.TRIAL, nextDate = today),
            ),
            chores = listOf(Chore(name = "Smoke alarms", nextDue = today)),
        )
        val lines = d.morningLines(today)
        assertEquals(3, lines.size)
        assertTrue(lines[0], lines[0].startsWith("Car insurance renewal due") && "€640" in lines[0])
        assertTrue(lines[1], "trial ends today" in lines[1])
        assertTrue(lines[2], "Smoke alarms is due today" == lines[2])
    }

    @Test
    fun upcomingSkipsFarAwayAndSortsByDate() {
        val d = HomeData(
            payments = listOf(
                Payment(name = "Later", type = PayType.BILL, nextDate = today.plusDays(40)),
                Payment(name = "Soon", type = PayType.BILL, nextDate = today.plusDays(3)),
                Payment(name = "Overdue", type = PayType.BILL, nextDate = today.minusDays(2)),
            ),
        )
        val u = d.upcoming(today, 14)
        assertEquals(listOf("Overdue", "Soon"), u.map { it.title })
        assertTrue(u[0].overdue)
    }

    @Test
    fun ingredientsSkipWhatIsOnTheList() {
        val d = HomeData(shopping = listOf(ShopItem(text = "onion"), ShopItem(text = "Mince", done = true)))
        assertEquals(listOf("Mince", "Spaghetti"), d.notOnList(listOf("Mince", " Spaghetti ", "Onion", "spaghetti", "")))
    }

    @Test
    fun aisles() {
        assertEquals("Dairy & eggs", Aisles.categorise("6 eggs"))
        assertEquals("Fruit & veg", Aisles.categorise("Iceberg lettuce"))
        assertEquals("Frozen", Aisles.categorise("frozen peas"))
        assertEquals("Cupboard", Aisles.categorise("Tomato puree"))
        assertEquals("Fruit & veg", Aisles.categorise("Tomatoes"))
        assertEquals("Household", Aisles.categorise("Toilet roll"))
        assertEquals("Meat & fish", Aisles.categorise("500g beef mince"))
        assertEquals("Cupboard", Aisles.categorise("Rice"))
        assertEquals("Other", Aisles.categorise("Birthday card"))
    }

    @Test
    fun backupRoundTrip() {
        val d = HomeData(
            payments = listOf(Payment(name = "Netflix", type = PayType.SUBSCRIPTION, amount = 12.99, nextDate = today)),
            bins = listOf(Bin(name = "Green", firstDate = today)),
            recipes = listOf(Recipe(name = "Curry", ingredients = listOf("Rice"), steps = listOf("Cook it"), time = "30 min")),
        )
        val text = HomeStore.json.encodeToString(HomeData.serializer(), d)
        assertEquals(d, HomeStore.json.decodeFromString(HomeData.serializer(), text))
        // Unknown fields from a newer version are ignored.
        val withExtra = text.replaceFirst("{", "{\"futureThing\":1,")
        assertEquals(d, HomeStore.json.decodeFromString(HomeData.serializer(), withExtra))
    }
}
