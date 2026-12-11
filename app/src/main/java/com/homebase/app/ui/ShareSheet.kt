package com.homebase.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.homebase.app.data.Recipe
import com.homebase.app.data.addShopping
import com.homebase.app.web.RecipeImport
import kotlinx.coroutines.launch

/** Shown when you share text or a link to Home Base from another app. [onDone] gets the tab to open, if any. */
@Composable
fun ShareSheet(subject: String, text: String, onDone: (String?) -> Unit) {
    val url = Regex("""https?://\S+""").find(text)?.value
    val scope = rememberCoroutineScope()
    var typing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    if (typing) {
        val name = subject.ifBlank { text.replace(url.orEmpty(), "").trim() }.take(80)
        RecipeEditor(Recipe(name = name, link = url.orEmpty()), isNew = true, onDismiss = { onDone("food") })
        return
    }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text("Add to Home Base") },
        text = {
            Column {
                Text(if (url != null) subject.ifBlank { url } else text.take(200))
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                error?.let { Hint(it) }
            }
        },
        confirmButton = {
            Column {
                if (url != null && error == null) {
                    FilledTonalButton(onClick = {
                        importing = true
                        scope.launch {
                            try {
                                saveRecipe(RecipeImport.fetch(url))
                                onDone("food")
                            } catch (e: RecipeImport.ImportError) {
                                error = e.message
                            }
                            importing = false
                        }
                    }, enabled = !importing, modifier = Modifier.fillMaxWidth()) { Text("Save recipe") }
                }
                if (error != null) {
                    FilledTonalButton(onClick = { typing = true }, modifier = Modifier.fillMaxWidth()) { Text("Type the recipe in") }
                }
                FilledTonalButton(onClick = {
                    val lines = if (url != null) listOf(subject.ifBlank { url }) else text.split("\n", ",").map { it.trim().removePrefix("-").removePrefix("•").trim() }.filter { it.isNotEmpty() }
                    edit { d -> d.addShopping(lines) }
                    onDone("food")
                }, enabled = !importing, modifier = Modifier.fillMaxWidth()) { Text("Add to shopping list") }
                FilledTonalButton(onClick = {
                    edit { d -> d.copy(notes = (d.notes.trimEnd() + "\n" + (if (subject.isNotBlank()) "$subject: " else "") + text).trim()) }
                    onDone("today")
                }, enabled = !importing, modifier = Modifier.fillMaxWidth()) { Text("Add to notes") }
            }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}
