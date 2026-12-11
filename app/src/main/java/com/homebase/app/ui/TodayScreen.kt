package com.homebase.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.homebase.app.R
import com.homebase.app.data.HomeData
import com.homebase.app.data.HomeStore
import com.homebase.app.data.PayType
import com.homebase.app.data.Payment
import com.homebase.app.data.QuickLink
import com.homebase.app.data.Suggestion
import com.homebase.app.data.friendly
import com.homebase.app.data.money
import com.homebase.app.data.nextCollection
import com.homebase.app.data.upcoming
import com.homebase.app.data.withAmount
import com.homebase.app.system.Weather
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(data: HomeData, openSettings: () -> Unit, openTab: (String) -> Unit) {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var weather by remember { mutableStateOf(Weather.cached(ctx)) }
    val s = data.settings
    LaunchedEffect(s.place, s.lat, s.lon) {
        if (s.lat != null && s.lon != null) weather = Weather.refresh(ctx, s.place, s.lat, s.lon)
    }
    var adding by remember { mutableStateOf<Suggestion?>(null) }
    var linkEditor by remember { mutableStateOf(false) }
    var readsEmail by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        readsEmail = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
        onPauseOrDispose { }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            ScreenTitle(
                today.format(DateTimeFormatter.ofPattern("EEEE", Locale.getDefault())),
                today.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault())),
            ) {
                IconButton(onClick = openSettings) { Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings") }
            }
        }

        if (!s.setupHidden) {
            item { SetupCard(data, readsEmail, openSettings, openTab) }
        }

        // Weather
        item {
            val w = weather
            if (s.lat == null) {
                SectionCard("Weather") { Hint("Choose your town in Settings to see the forecast here.") }
            } else if (w != null) {
                val (icon, desc) = Weather.describe(w.code)
                SectionCard("Weather · ${w.place.substringBefore(",")}") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$icon ${w.temp.roundToInt()}°", style = MaterialTheme.typography.displaySmall)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("$desc · ${w.rainChance}% chance of rain")
                            Text("High ${w.high.roundToInt()}° · Low ${w.low.roundToInt()}°", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (w.tomorrowHigh != null && w.tomorrowCode != null) {
                        val (tIcon, tDesc) = Weather.describe(w.tomorrowCode)
                        Text("Tomorrow: $tIcon $tDesc, ${w.tomorrowHigh.roundToInt()}°, ${w.tomorrowRain ?: 0}% rain", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }

        // Found in email
        if (data.suggestions.isNotEmpty()) {
            item {
                SectionCard("From your email (${data.suggestions.size})") {
                    data.suggestions.sortedBy { it.date ?: today }.forEachIndexed { i, sg ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        SuggestionRow(sg, data.settings.currency, today, onAdd = { adding = sg })
                    }
                }
            }
        }

        // Today at a glance
        item {
            SectionCard("Today") {
                var any = false
                data.bins.nextCollection(today)?.let { (day, bins) ->
                    val days = ChronoUnit.DAYS.between(today, day)
                    if (days <= 6) {
                        any = true
                        val whenText = when (days) { 0L -> "today"; 1L -> "tomorrow (put out tonight)"; else -> day.friendly(today) }
                        Row(Modifier.fillMaxWidth().clickable { openTab("home") }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            bins.forEach { Dot(it.colour); Spacer(Modifier.width(4.dp)) }
                            Spacer(Modifier.width(6.dp))
                            Text("${bins.joinToString(" + ") { it.name }} $whenText")
                        }
                    }
                }
                val toBuy = data.shopping.count { !it.done }
                if (toBuy > 0) {
                    any = true
                    Text("🛒 $toBuy on the shopping list", Modifier.fillMaxWidth().clickable { openTab("food") }.padding(vertical = 4.dp))
                }
                if (!any && data.bins.isEmpty()) Hint("Add your bins on the Home tab to see collection days here.")
            }
        }

        // Coming up
        item {
            val items = data.upcoming(today, 14)
            SectionCard("Coming up (2 weeks)") {
                if (items.isEmpty()) Hint("Nothing due. Bills, subscriptions, renewals and chores show here.")
                items.forEach { u ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(u.title, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                        Text(u.detail, color = if (u.overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Deliveries
        val parcels = data.deliveries.filter { !it.delivered }
        if (parcels.isNotEmpty()) {
            item {
                SectionCard("On the way") {
                    parcels.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("📦 ${p.from}", fontWeight = FontWeight.Medium)
                                Text(
                                    p.title + (p.expected?.let { " · expected ${it.friendly(today)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = { edit { d -> d.copy(deliveries = d.deliveries.map { if (it.id == p.id) it.copy(delivered = true, seen = today) else it }) } }) { Text("Got it") }
                        }
                    }
                }
            }
        }

        // Links
        item {
            SectionCard("Links", action = { TextButton(onClick = { linkEditor = true }) { Text("Edit") } }) {
                if (data.links.isEmpty()) Hint("Add the websites you open every day (bank, council, school, work rota…).")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.links.forEach { l ->
                        AssistChip(onClick = { ctx.openLink(l.url) }, label = { Text(l.label) })
                    }
                }
            }
        }

        // Notes
        item {
            SectionCard("Notes") {
                var text by remember { mutableStateOf(data.notes) }
                LaunchedEffect(text) {
                    delay(600)
                    if (text != HomeStore.current.notes) edit { it.copy(notes = text) }
                }
                OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 3, placeholder = { Text("Anything to remember…") })
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    adding?.let { sg ->
        PaymentEditor(
            initial = Payment(
                name = sg.name, type = sg.kind.payType ?: PayType.BILL, amount = sg.amount,
                cycle = sg.cycle, nextDate = sg.date ?: today.plusMonths(1),
            ),
            currency = data.settings.currency,
            isNew = true,
            onDismiss = { adding = null },
            onSave = { p ->
                edit { d -> d.copy(payments = d.payments + p, suggestions = d.suggestions.filterNot { it.id == sg.id }) }
                adding = null
            },
        )
    }
    if (linkEditor) LinksEditor(data.links, onDismiss = { linkEditor = false })
}

private class SetupStep(val label: String, val done: Boolean, val open: () -> Unit)

@Composable
private fun SetupCard(data: HomeData, readsEmail: Boolean, openSettings: () -> Unit, openTab: (String) -> Unit) {
    val steps = listOf(
        SetupStep("Pick your town for the weather", data.settings.lat != null, openSettings),
        SetupStep("Add your bins", data.bins.isNotEmpty()) { openTab("home") },
        SetupStep("Let Home Base read email notifications", readsEmail, openSettings),
        SetupStep("Add a bill or subscription", data.payments.isNotEmpty()) { openTab("money") },
    )
    if (steps.all { it.done }) return
    SectionCard("Get set up", action = {
        TextButton(onClick = { edit { d -> d.copy(settings = d.settings.copy(setupHidden = true)) } }) { Text("Hide") }
    }) {
        steps.forEach { step ->
            Row(
                Modifier.fillMaxWidth().clickable(enabled = !step.done, onClick = step.open).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (step.done) "✓" else "○", modifier = Modifier.width(28.dp),
                    color = if (step.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    step.label, modifier = Modifier.weight(1f),
                    color = if (step.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                if (!step.done) Text("›", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SuggestionRow(sg: Suggestion, currency: String, today: LocalDate, onAdd: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        val bits = buildList {
            add(sg.kind.label)
            sg.amount?.let { add(money(it, currency)) }
            sg.previousAmount?.takeIf { sg.amount != null && it != sg.amount }?.let { add("was ${money(it, currency)}") }
            sg.date?.let { add((if (sg.dateGuessed) "around " else "") + it.friendly(today).removePrefix("on ")) }
        }
        Text(if (sg.updatesId != null) "Update ${sg.name}?" else sg.name, fontWeight = FontWeight.Medium)
        Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (sg.subject.isNotBlank()) {
            Text("“${sg.subject.take(90)}”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            if (sg.updatesId != null) {
                FilledTonalButton(onClick = {
                    edit { d ->
                        d.copy(
                            payments = d.payments.map { p ->
                                if (p.id == sg.updatesId) p.withAmount(sg.amount ?: p.amount, today).copy(nextDate = sg.date ?: p.nextDate, anchorDay = (sg.date ?: p.nextDate).dayOfMonth) else p
                            },
                            suggestions = d.suggestions.filterNot { it.id == sg.id },
                        )
                    }
                }) { Text("Update") }
            } else {
                FilledTonalButton(onClick = onAdd) { Text("Add…") }
            }
            TextButton(onClick = { edit { d -> d.copy(suggestions = d.suggestions.filterNot { it.id == sg.id }) } }) { Text("Dismiss") }
            TextButton(onClick = {
                edit { d -> d.copy(suggestions = d.suggestions.filterNot { it.id == sg.id }, ignoredNames = d.ignoredNames + sg.name) }
            }) { Text("Never") }
        }
    }
}

@Composable
private fun LinksEditor(links: List<QuickLink>, onDismiss: () -> Unit) {
    var label by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    EditorDialog(
        "Links", onDismiss = onDismiss,
        onSave = if (label.isNotBlank() && url.isNotBlank()) {
            { edit { it.copy(links = it.links + QuickLink(label = label.trim(), url = url.trim())) }; label = ""; url = "" }
        } else null,
        saveLabel = "Add",
    ) {
        links.forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(l.label, fontWeight = FontWeight.Medium)
                    Text(l.url, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { edit { d -> d.copy(links = d.links.filterNot { it.id == l.id }) } }) { Text("Remove") }
            }
        }
        TextIn("Name (e.g. Bank)", label, { label = it })
        TextIn("Address (e.g. aib.ie)", url, { url = it })
    }
}
