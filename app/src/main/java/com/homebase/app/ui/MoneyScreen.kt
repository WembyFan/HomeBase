package com.homebase.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homebase.app.data.Cycle
import com.homebase.app.data.HomeData
import com.homebase.app.data.PayType
import com.homebase.app.data.Payment
import com.homebase.app.data.advanced
import com.homebase.app.data.friendly
import com.homebase.app.data.money
import com.homebase.app.data.priceChange
import com.homebase.app.data.withAmount
import com.homebase.app.data.monthlyTotal
import com.homebase.app.data.yearlyTotal
import java.time.LocalDate
import kotlin.math.abs

@Composable
fun MoneyScreen(data: HomeData) {
    val today = LocalDate.now()
    val cur = data.settings.currency
    var filter by remember { mutableStateOf<PayType?>(null) }
    var editing by remember { mutableStateOf<Payment?>(null) }
    var isNew by remember { mutableStateOf(false) }

    val list = data.payments.filter { filter == null || it.type == filter }.sortedBy { it.nextDate }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenTitle("Money", "Subscriptions, bills, renewals and free trials") {
                FilledTonalButton(onClick = {
                    isNew = true
                    editing = Payment(name = "", type = filter ?: PayType.SUBSCRIPTION, nextDate = today.plusMonths(1))
                }) { Text("+ Add") }
            }
        }
        item {
            SectionCard("Per month") {
                val subs = data.payments.monthlyTotal(PayType.SUBSCRIPTION)
                val bills = data.payments.monthlyTotal(PayType.BILL)
                val renewals = data.payments.monthlyTotal(PayType.RENEWAL)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Total("Subscriptions", money(subs, cur))
                    Total("Bills", money(bills, cur))
                    Total("Renewals", money(renewals, cur))
                }
                Text(
                    "About ${money(data.payments.yearlyTotal(), cur)} a year in total. Bills and renewals are spread per month.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("All") })
                PayType.entries.forEach { t ->
                    FilterChip(selected = filter == t, onClick = { filter = t }, label = { Text(t.label + "s") })
                }
            }
        }
        if (list.isEmpty()) {
            item {
                SectionCard("Nothing here yet") {
                    Hint("Tap + Add, or turn on email reading in Settings and Home Base will spot bills, subscriptions and renewals for you.")
                }
            }
        }
        items(list, key = { it.id }) { p ->
            PaymentRow(p, cur, today, onClick = { isNew = false; editing = p })
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    editing?.let { p ->
        PaymentEditor(
            initial = p, currency = cur, isNew = isNew,
            onDismiss = { editing = null },
            onSave = { saved ->
                edit { d -> d.copy(payments = if (isNew) d.payments + saved else d.payments.map { if (it.id == saved.id) saved else it }) }
                editing = null
            },
            onDelete = if (isNew) null else ({ edit { d -> d.copy(payments = d.payments.filterNot { it.id == p.id }) }; editing = null }),
        )
    }
}

@Composable
private fun Total(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PaymentRow(p: Payment, cur: String, today: LocalDate, onClick: () -> Unit) {
    val overdue = p.nextDate.isBefore(today)
    SectionCard(p.name, modifier = Modifier.clickable(onClick = onClick)) {
        val what = when (p.type) {
            PayType.SUBSCRIPTION -> "Renews"
            PayType.BILL -> if (overdue) "Was due" else "Due"
            PayType.RENEWAL -> "Renews"
            PayType.TRIAL -> "Trial ends"
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "$what ${p.nextDate.friendly(today).removePrefix("on ")}",
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    listOfNotNull(p.type.label, p.cycle.takeIf { it != Cycle.ONCE }?.label?.lowercase(), p.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                p.amount?.let { Text(money(it, cur), style = MaterialTheme.typography.titleMedium) }
                p.priceChange(today)?.let { change ->
                    Text(
                        (if (change > 0) "▲ up " else "▼ down ") + money(abs(change), cur),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (change > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        when {
            p.type == PayType.BILL && !p.nextDate.isAfter(today.plusDays(p.remindDays.toLong())) -> Row(Modifier.padding(top = 4.dp)) {
                FilledTonalButton(onClick = {
                    edit { d ->
                        d.copy(
                            payments = if (p.cycle == Cycle.ONCE) d.payments.filterNot { it.id == p.id }
                            else d.payments.map { if (it.id == p.id) it.advanced() else it },
                        )
                    }
                }) { Text(if (p.cycle == Cycle.ONCE) "Paid (remove)" else "Paid: next one ${p.advanced().nextDate.friendly(today).removePrefix("on ")}") }
            }
            p.type == PayType.TRIAL -> Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val ctx = LocalContext.current
                TextButton(onClick = { ctx.openCancelHelp(p.name) }) { Text("How to cancel") }
                TextButton(onClick = { edit { d -> d.copy(payments = d.payments.filterNot { it.id == p.id }) } }) { Text("Cancelled it") }
                TextButton(onClick = {
                    edit { d -> d.copy(payments = d.payments.map { if (it.id == p.id) it.copy(type = PayType.SUBSCRIPTION, remindDays = PayType.SUBSCRIPTION.defaultRemindDays, cycle = if (it.cycle == Cycle.ONCE) Cycle.MONTHLY else it.cycle) else it }) }
                }) { Text("Keeping it") }
            }
        }
    }
}

@Composable
fun PaymentEditor(
    initial: Payment,
    currency: String,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (Payment) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf(initial.name) }
    var type by remember { mutableStateOf(initial.type) }
    var amount by remember { mutableStateOf(moneyText(initial.amount)) }
    var cycle by remember { mutableStateOf(initial.cycle) }
    var date by remember { mutableStateOf(initial.nextDate) }
    var remind by remember { mutableStateOf(initial.remindDays.toString()) }
    var note by remember { mutableStateOf(initial.note) }
    val title = if (isNew) "Add ${type.label.lowercase()}" else "Edit ${initial.name}"
    EditorDialog(
        title, onDismiss = onDismiss, onDelete = onDelete,
        onSave = if (name.isNotBlank()) {
            {
                onSave(
                    initial.withAmount(parseMoney(amount), LocalDate.now()).copy(
                        name = name.trim(), type = type, cycle = cycle, nextDate = date,
                        remindDays = remind.toIntOrNull()?.coerceIn(0, 120) ?: type.defaultRemindDays, note = note.trim(),
                        anchorDay = date.dayOfMonth,
                    ),
                )
            }
        } else null,
    ) {
        TextIn("Name (e.g. Netflix, Car insurance)", name, { name = it })
        Chooser("Type", PayType.entries, type, { it.label }, { t ->
            if (remind == type.defaultRemindDays.toString()) remind = t.defaultRemindDays.toString()
            if (t == PayType.RENEWAL && cycle == Cycle.MONTHLY) cycle = Cycle.YEARLY
            type = t
        })
        TextIn("Amount ($currency)", amount, { amount = it }, number = true)
        Chooser("Repeats", Cycle.entries, cycle, { it.label }, { cycle = it })
        val dateLabel = when (type) {
            PayType.SUBSCRIPTION -> "Next renewal"
            PayType.BILL -> "Next due"
            PayType.RENEWAL -> "Renewal date"
            PayType.TRIAL -> "Trial ends"
        }
        DateField(dateLabel, date, { date = it })
        TextIn("Remind me this many days before", remind, { remind = it.filter { c -> c.isDigit() } }, number = true)
        TextIn("Note (optional)", note, { note = it })
        if (type == PayType.RENEWAL) Hint("Tip: set the reminder 3 weeks out so there's time to compare quotes.")
        if (!isNew && (type == PayType.SUBSCRIPTION || type == PayType.TRIAL)) {
            val ctx = LocalContext.current
            TextButton(onClick = { ctx.openCancelHelp(name) }) { Text("How to cancel ${name.ifBlank { "it" }}") }
        }
    }
}
