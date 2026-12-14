package com.homebase.app.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.homebase.app.BuildConfig
import com.homebase.app.data.HomeData
import com.homebase.app.data.HomeStore
import com.homebase.app.data.ScanEntry
import com.homebase.app.data.Secrets
import com.homebase.app.data.friendly
import com.homebase.app.data.minutesLabel
import com.homebase.app.data.short
import com.homebase.app.email.EmailClassifier
import com.homebase.app.email.EmailNotificationListener
import com.homebase.app.email.InboxScanner
import com.homebase.app.email.ScanWorker
import com.homebase.app.system.Reminders
import com.homebase.app.system.Weather
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(data: HomeData, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = data.settings

    var listenerOn by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        listenerOn = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
        onPauseOrDispose { }
    }

    Surface(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
            item {
                ScreenTitle("Settings") { TextButton(onClick = onClose) { Text("Done") } }
            }

            // ---------- Weather ----------
            item {
                var query by remember { mutableStateOf("") }
                var results by remember { mutableStateOf<List<Weather.Place>>(emptyList()) }
                var status by remember { mutableStateOf<String?>(null) }
                SectionCard("Weather") {
                    Hint(if (s.place.isBlank()) "Choose your town for the forecast on Today and the widget." else "Showing weather for ${s.place}.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(query, { query = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Town (e.g. Ennis)") })
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = {
                            status = "Searching…"
                            scope.launch {
                                results = runCatching { Weather.search(query) }.getOrElse { emptyList() }
                                status = if (results.isEmpty()) "No towns found. Check the spelling, or your connection." else null
                            }
                        }, enabled = query.isNotBlank()) { Text("Find") }
                    }
                    status?.let { Hint(it) }
                    results.forEach { p ->
                        Text(p.label, Modifier.fillMaxWidth().clickable {
                            edit { d -> d.copy(settings = d.settings.copy(place = p.label, lat = p.lat, lon = p.lon)) }
                            results = emptyList(); query = ""
                            scope.launch { Weather.refresh(ctx, p.label, p.lat, p.lon, force = true) }
                        }.padding(vertical = 10.dp))
                    }
                    Hint("Forecast from Open-Meteo. Only the town you pick is sent.")
                }
            }

            // ---------- Reminders ----------
            item {
                val times = (5 * 2..23 * 2).map { it * 30 }
                SectionCard("Reminders") {
                    Chooser("Morning summary", times, s.morningAt, { minutesLabel(it) }, { m ->
                        edit { d -> d.copy(settings = d.settings.copy(morningAt = m)) }; Reminders.scheduleAll(ctx)
                    })
                    Spacer(Modifier.height(6.dp))
                    Chooser("Bins reminder (evening before)", times, s.binsAt, { minutesLabel(it) }, { m ->
                        edit { d -> d.copy(settings = d.settings.copy(binsAt = m)) }; Reminders.scheduleAll(ctx)
                    })
                    Spacer(Modifier.height(6.dp))
                    Chooser("Currency", listOf("€", "£", "$"), s.currency, { it }, { c -> edit { d -> d.copy(settings = d.settings.copy(currency = c)) } })
                    Hint("The morning summary lists bills and renewals coming up (using each one's \"remind me\" days), trials ending and jobs due.")
                }
            }

            // ---------- Email: notifications ----------
            item {
                SectionCard("Email notifications") {
                    Hint("Home Base reads the sender, subject and preview of new email notifications (Gmail, Outlook and other email apps only) and suggests bills, subscriptions, renewals, trials and deliveries. Nothing leaves your phone.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (listenerOn) "✅ Access granted" else "Access not granted yet", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        OutlinedButton(onClick = {
                            val intent = if (Build.VERSION.SDK_INT >= 30) {
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, EmailNotificationListener::class.java).flattenToString())
                            } else {
                                Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                            }
                            runCatching { ctx.startActivity(intent) }.onFailure { ctx.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) }
                        }) { Text(if (listenerOn) "Change" else "Give access") }
                    }
                    if (!listenerOn) {
                        Hint("If the switch is greyed out (\"Restricted setting\"): open Settings › Apps › Home Base, tap ⋮ (top right) › Allow restricted settings, then come back and try again. Android does this for apps installed from a file.")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Suggest things from notifications", Modifier.weight(1f))
                        Switch(checked = s.watchNotifications, onCheckedChange = { on -> edit { d -> d.copy(settings = d.settings.copy(watchNotifications = on)) } })
                    }
                }
            }

            // ---------- Email: Gmail inbox scan ----------
            item { GmailCard(data) }

            if (data.ignoredNames.isNotEmpty()) {
                item {
                    SectionCard("Never suggest") {
                        data.ignoredNames.forEach { n ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(n, Modifier.weight(1f))
                                TextButton(onClick = { edit { d -> d.copy(ignoredNames = d.ignoredNames - n) } }) { Text("Allow again") }
                            }
                        }
                    }
                }
            }

            // ---------- Backup ----------
            item { BackupCard() }

            item {
                SectionCard("About") {
                    Hint("Home Base ${BuildConfig.VERSION_NAME}. Everything is stored on this phone. Weather comes from Open-Meteo; the inbox scan talks only to Gmail.")
                }
            }
            item { Spacer(Modifier.height(32.dp)) }
        }
    }
}

@Composable
private fun GmailStatus(data: HomeData) {
    val s = data.settings
    val today = LocalDate.now()
    val lastScanned = s.lastScan?.let { "last scanned ${it.friendly(today).removePrefix("on ")}" }
    when {
        s.gmailRejectedOn != null -> Text(
            if (s.gmailOkOn == null) "Gmail didn't accept that address and app password. The app password is the 16 letters Google showed you, not your normal password."
            else "Gmail stopped accepting the app password ${s.gmailRejectedOn.friendly(today).removePrefix("on ")}. Make a new one and save it above.",
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
        )
        s.gmailOkOn != null -> Text(
            listOfNotNull("✓ Connected to ${s.gmailAddress}", lastScanned).joinToString(" · "),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
        )
        lastScanned != null -> Hint(lastScanned.replaceFirstChar { it.uppercase() } + ".")
    }
}

@Composable
private fun GmailCard(data: HomeData) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = data.settings
    var address by remember { mutableStateOf(s.gmailAddress) }
    var password by remember { mutableStateOf("") }
    var hasPassword by remember { mutableStateOf(Secrets.has(ctx, Secrets.GMAIL_APP_PASSWORD)) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var showLog by remember { mutableStateOf(false) }

    SectionCard("Gmail inbox scan") {
        Hint("Looks through your Gmail inbox (the last 13 months the first time) for bills, subscriptions, renewals and trials you already have, then suggests them on Today. Needs a Google app password: your normal password won't work, and the app password can only read mail, not change your Google account.")
        TextButton(onClick = { ctx.openLink("https://myaccount.google.com/apppasswords") }) {
            Text("Create an app password (needs 2-Step Verification)")
        }
        TextIn("Gmail address", address, { address = it.trim() })
        OutlinedTextField(
            value = password, onValueChange = { password = it }, singleLine = true,
            label = { Text(if (hasPassword) "App password (saved, type to replace)" else "App password (16 letters)") },
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                edit { d -> d.copy(settings = d.settings.copy(gmailAddress = address)) }
                if (password.isNotBlank()) {
                    Secrets.put(ctx, Secrets.GMAIL_APP_PASSWORD, password.replace(" ", ""))
                    password = ""
                    hasPassword = true
                }
                if (!hasPassword) {
                    result = "Saved."
                    return@FilledTonalButton
                }
                busy = true
                result = "Saved. Checking with Gmail…"
                scope.launch {
                    result = try {
                        ScanWorker.checkLogin(ctx)
                        null
                    } catch (e: InboxScanner.ScanError) {
                        e.message.takeUnless { e.rejected }
                    }
                    busy = false
                }
            }, enabled = !busy && address.contains("@")) { Text("Save") }
            if (hasPassword) {
                TextButton(onClick = {
                    Secrets.put(ctx, Secrets.GMAIL_APP_PASSWORD, null)
                    hasPassword = false
                    edit { d -> d.copy(settings = d.settings.copy(scanDaily = false, gmailOkOn = null, gmailRejectedOn = null)) }
                    ScanWorker.schedule(ctx, false)
                    result = "App password removed from this phone."
                }) { Text("Forget password") }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(onClick = {
                busy = true
                result = "Scanning… the first scan can take a minute."
                scope.launch {
                    result = try {
                        val n = ScanWorker.scan(ctx)
                        if (n == 0) "Done. Nothing new found." else "Done. Found $n thing${if (n == 1) "" else "s"}: see Today."
                    } catch (e: InboxScanner.ScanError) {
                        e.message.takeUnless { e.rejected }
                    } catch (e: Exception) {
                        "Scan failed: ${e.message ?: e.javaClass.simpleName}"
                    }
                    busy = false
                }
            }, enabled = !busy && hasPassword && s.gmailAddress.isNotBlank()) { Text("Scan now") }
            if (busy) {
                Spacer(Modifier.width(12.dp))
                CircularProgressIndicator(Modifier.width(24.dp).height(24.dp), strokeWidth = 3.dp)
            }
        }
        result?.let { Hint(it) }
        GmailStatus(data)
        if (data.scanLog.isNotEmpty()) {
            TextButton(onClick = { showLog = true }) { Text("What the scan checked (${data.scanLog.size})") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scan every day", Modifier.weight(1f))
            Switch(
                checked = s.scanDaily, enabled = hasPassword,
                onCheckedChange = { on ->
                    edit { d -> d.copy(settings = d.settings.copy(scanDaily = on)) }
                    ScanWorker.schedule(ctx, on)
                },
            )
        }
    }
    if (showLog) ScanLogDialog(data.scanLog) { showLog = false }
}

@Composable
private fun ScanLogDialog(entries: List<ScanEntry>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        title = { Text("What the scan checked") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(entries.asReversed()) { e ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(e.subject.ifBlank { "(no subject)" }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${EmailClassifier.senderName(e.from)} · ${e.received.short()}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(e.outcome, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
    )
}

@Composable
private fun BackupCard() {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(HomeStore.exportJson().toByteArray()) }
            "Backup saved."
        }.getOrElse { "Couldn't save: ${it.message}" }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = runCatching {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
            HomeStore.importJson(text)
            Reminders.scheduleAll(ctx)
            "Restored."
        }.getOrElse { "That file isn't a Home Base backup." }
    }
    SectionCard("Backup") {
        Hint("Saves everything (except the Gmail app password) to a file you choose, e.g. in Downloads or Google Drive.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { save.launch("homebase-backup-${LocalDate.now()}.json") }) { Text("Back up") }
            OutlinedButton(onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Restore") }
        }
        status?.let { Hint(it) }
    }
}
