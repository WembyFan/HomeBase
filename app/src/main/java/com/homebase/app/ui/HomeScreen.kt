package com.homebase.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.homebase.app.data.Bin
import com.homebase.app.data.Chore
import com.homebase.app.data.Every
import com.homebase.app.data.HomeData
import com.homebase.app.data.dayName
import com.homebase.app.data.doneOn
import com.homebase.app.data.everyLabel
import com.homebase.app.data.friendly
import com.homebase.app.data.minutesLabel
import com.homebase.app.data.moved
import com.homebase.app.data.nextOn
import com.homebase.app.data.short
import com.homebase.app.data.skipped
import java.time.LocalDate

private val BIN_COLOURS = listOf(
    0xFF424242 to "Black", 0xFF1E88E5 to "Blue", 0xFF43A047 to "Green", 0xFF8D6E63 to "Brown",
    0xFF9E9E9E to "Grey", 0xFFFDD835 to "Yellow", 0xFFE53935 to "Red", 0xFF8E24AA to "Purple",
)

@Composable
fun HomeScreen(data: HomeData) {
    val today = LocalDate.now()
    var bin by remember { mutableStateOf<Bin?>(null) }
    var binNew by remember { mutableStateOf(false) }
    var chore by remember { mutableStateOf<Chore?>(null) }
    var changing by remember { mutableStateOf<Bin?>(null) }
    var choreNew by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize()) {
        item { ScreenTitle("Home", "Bins and jobs around the house") }

        item {
            SectionCard("Bins", action = {
                TextButton(onClick = { binNew = true; bin = Bin(name = "", firstDate = today) }) { Text("+ Add bin") }
            }) {
                if (data.bins.isEmpty()) Hint("Add each bin with one collection date and how often it goes. You'll get a reminder at ${minutesLabel(data.settings.binsAt)} the evening before.")
                data.bins.sortedBy { it.nextOn(today) }.forEach { b ->
                    val next = b.nextOn(today)
                    Row(Modifier.fillMaxWidth().clickable { binNew = false; bin = b }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(b.colour, 18)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.name, fontWeight = FontWeight.Medium)
                            val often = if (b.everyWeeks == 1) "Every week" else "Every ${b.everyWeeks} weeks"
                            val moved = if (b.moves.any { it.to == next }) " · this one moved" else ""
                            Text(often + moved, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { changing = b }) { Text(next.friendly(today).removePrefix("on ").replaceFirstChar { it.uppercase() } + " ›") }
                    }
                }
            }
        }

        item {
            SectionCard("Jobs", action = {
                TextButton(onClick = { choreNew = true; chore = Chore(name = "", nextDue = today) }) { Text("+ Add job") }
            }) {
                if (data.chores.isEmpty()) Hint("Regular jobs like changing the bedding, cleaning the oven, the boiler service or testing the smoke alarms. Tick them off and the next date is set for you.")
                data.chores.sortedBy { it.nextDue }.forEachIndexed { i, c ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    ChoreRow(c, today, onEdit = { choreNew = false; chore = c })
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    bin?.let { b -> BinEditor(b, binNew, onDismiss = { bin = null }) }
    chore?.let { c -> ChoreEditor(c, choreNew, onDismiss = { chore = null }) }
    changing?.let { b -> BinDayDialog(b, b.nextOn(today), onDismiss = { changing = null }) }
}

@Composable
private fun ChoreRow(c: Chore, today: LocalDate, onEdit: () -> Unit) {
    val overdue = c.nextDue.isBefore(today)
    val due = c.nextDue.friendly(today).removePrefix("on ")
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.name, fontWeight = FontWeight.Medium)
            Text(
                if (overdue) "Overdue: was due $due" else "Due $due",
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                c.everyLabel.replaceFirstChar { it.uppercase() } + (c.lastDone?.let { " · last done ${it.friendly(today).removePrefix("on ")}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = { edit { d -> d.copy(chores = d.chores.map { if (it.id == c.id) it.skipped() else it }) } }) { Text("Skip") }
        FilledTonalButton(onClick = { edit { d -> d.copy(chores = d.chores.map { if (it.id == c.id) it.doneOn(today) else it }) } }) { Text("Done") }
    }
}

/** Skip or move one collection, e.g. over Christmas. */
@Composable
private fun BinDayDialog(bin: Bin, day: LocalDate, onDismiss: () -> Unit) {
    var moveTo by remember { mutableStateOf(day.plusDays(1)) }
    fun save(change: Bin) {
        edit { d -> d.copy(bins = d.bins.map { if (it.id == bin.id) change else it }) }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${bin.name} · ${day.dayName()} ${day.short()}") },
        text = {
            Column {
                Hint("Collections often change around bank holidays. Change just this one; the rest stay the same.")
                DateField("Move it to", moveTo, { moveTo = it }, Modifier.padding(top = 8.dp))
                if (bin.moves.isNotEmpty()) {
                    TextButton(onClick = { save(bin.copy(moves = emptyList())) }) { Text("Undo changes") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(bin.moved(day, moveTo)) }) { Text("Move") } },
        dismissButton = {
            Row {
                TextButton(onClick = { save(bin.moved(day, null)) }) { Text("Skip this one") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun BinEditor(initial: Bin, isNew: Boolean, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var colour by remember { mutableStateOf(initial.colour) }
    var weeks by remember { mutableStateOf(initial.everyWeeks) }
    var date by remember { mutableStateOf(initial.firstDate) }
    EditorDialog(
        if (isNew) "Add bin" else "Edit bin",
        onDismiss = onDismiss,
        onSave = if (name.isNotBlank()) {
            {
                val b = initial.copy(name = name.trim(), colour = colour, everyWeeks = weeks, firstDate = date)
                edit { d -> d.copy(bins = if (isNew) d.bins + b else d.bins.map { if (it.id == b.id) b else it }) }
                onDismiss()
            }
        } else null,
        onDelete = if (isNew) null else ({ edit { d -> d.copy(bins = d.bins.filterNot { it.id == initial.id }) }; onDismiss() }),
    ) {
        TextIn("Name (e.g. Recycling, General, Compost)", name, { name = it })
        Text("Colour", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
            BIN_COLOURS.forEach { (c, label) ->
                val selected = c == colour
                androidx.compose.foundation.layout.Box(
                    Modifier.clickable { colour = c }
                        .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                        .padding(3.dp),
                ) { Dot(c, 22) }
            }
        }
        Chooser("Collected", listOf(1, 2, 3, 4), weeks, { if (it == 1) "every week" else "every $it weeks" }, { weeks = it })
        DateField("One collection date", date, { date = it })
        Hint("Pick any day it's collected (the next one is easiest). The rest are worked out from that.")
        HorizontalDivider()
    }
}

@Composable
private fun ChoreEditor(initial: Chore, isNew: Boolean, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var every by remember { mutableStateOf(initial.every.toString()) }
    var unit by remember { mutableStateOf(initial.unit) }
    var due by remember { mutableStateOf(initial.nextDue) }
    EditorDialog(
        if (isNew) "Add job" else "Edit job",
        onDismiss = onDismiss,
        onSave = if (name.isNotBlank()) {
            {
                val c = initial.copy(name = name.trim(), every = every.toIntOrNull()?.coerceIn(1, 365) ?: 1, unit = unit, nextDue = due)
                edit { d -> d.copy(chores = if (isNew) d.chores + c else d.chores.map { if (it.id == c.id) c else it }) }
                onDismiss()
            }
        } else null,
        onDelete = if (isNew) null else ({ edit { d -> d.copy(chores = d.chores.filterNot { it.id == initial.id }) }; onDismiss() }),
    ) {
        TextIn("Job (e.g. Change the bedding)", name, { name = it })
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextIn("Every", every, { every = it.filter { c -> c.isDigit() } }, Modifier.weight(1f), number = true)
            Spacer(Modifier.width(8.dp))
            Chooser("", Every.entries, unit, { it.label }, { unit = it }, Modifier.weight(1f))
        }
        DateField("Next due", due, { due = it })
        if (isNew) {
            Text("Ideas:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
            listOf(
                Triple("Change the bedding", 2, Every.WEEKS), Triple("Clean the oven", 3, Every.MONTHS),
                Triple("Test smoke alarms", 1, Every.MONTHS), Triple("Boiler service", 12, Every.MONTHS),
                Triple("Clean the gutters", 6, Every.MONTHS), Triple("Descale the kettle", 1, Every.MONTHS),
            ).forEach { (n, e, u) ->
                Text("• $n", Modifier.fillMaxWidth().clickable { name = n; every = e.toString(); unit = u }.padding(vertical = 6.dp))
            }
        }
    }
}
