package com.homebase.app.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.homebase.app.data.Aisles
import com.homebase.app.data.HomeData
import com.homebase.app.data.Recipe
import com.homebase.app.data.ShopItem
import com.homebase.app.data.addShopping
import com.homebase.app.data.notOnList
import com.homebase.app.data.shoppingText
import com.homebase.app.data.usuals
import com.homebase.app.web.RecipeImport
import kotlinx.coroutines.launch

@Composable
fun FoodScreen(data: HomeData) {
    var view by rememberSaveable { mutableStateOf("recipes") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val open = data.recipes.firstOrNull { it.id == openId }
    if (open != null) {
        RecipeView(open, data, onBack = { openId = null })
        return
    }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Food")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = view == "recipes", onClick = { view = "recipes" }, label = { Text("Recipes") })
            val toBuy = data.shopping.count { !it.done }
            FilterChip(selected = view == "shop", onClick = { view = "shop" }, label = { Text(if (toBuy > 0) "Shopping ($toBuy)" else "Shopping") })
        }
        if (view == "shop") ShoppingList(data) else Recipes(data, onOpen = { openId = it })
    }
}

/** Saves [recipe], or finds the one already saved from the same page. Returns its id. */
fun saveRecipe(recipe: Recipe): String {
    var id = recipe.id
    edit { d ->
        val same = d.recipes.firstOrNull { recipe.link.isNotBlank() && it.link == recipe.link }
        if (same != null) d.also { id = same.id } else d.copy(recipes = d.recipes + recipe)
    }
    return id
}

// ---------- Shopping ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShoppingList(data: HomeData) {
    val ctx = LocalContext.current
    var newItem by remember { mutableStateOf("") }
    fun add() {
        edit { d -> d.addShopping(newItem.split(",", "\n")) }
        newItem = ""
    }
    val groups = data.shopping.filter { !it.done }.groupBy { it.aisle }
    val done = data.shopping.filter { it.done }
    val usuals = data.usuals()

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newItem, onValueChange = { newItem = it }, modifier = Modifier.weight(1f), singleLine = true,
                    placeholder = { Text("Add items (comma-separated)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { add() }),
                )
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { add() }) { Text("Add") }
            }
        }
        if (usuals.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text("Your usuals", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    usuals.forEach { u -> SuggestionChip(onClick = { edit { d -> d.addShopping(listOf(u)) } }, label = { Text("+ $u") }) }
                }
            }
        }
        if (data.shopping.isEmpty()) item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Hint("The list is empty. Items are sorted into supermarket sections as you add them, and things you buy often show up as usuals.")
            }
        }
        if (groups.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Tap to tick off · swipe to remove", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, data.shoppingText())
                    ctx.startActivity(Intent.createChooser(send, "Send the shopping list"))
                }) { Text("Share list") }
            }
        }
        Aisles.ORDER.forEach { aisle ->
            val items = groups[aisle] ?: return@forEach
            item(key = "aisle-$aisle") {
                Text(aisle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp))
            }
            items(items, key = { it.id }) { ShopRow(it) }
        }
        if (done.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("In the trolley (${done.size})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { edit { d -> d.copy(shopping = d.shopping.filter { !it.done }) } }) { Text("Clear") }
                }
            }
            items(done, key = { it.id }) { ShopRow(it) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ShopRow(item: ShopItem) {
    val swipe = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = swipe,
        onDismiss = { edit { d -> d.copy(shopping = d.shopping.filterNot { it.id == item.id }) } },
        backgroundContent = {
            val end = swipe.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                contentAlignment = if (end) Alignment.CenterEnd else Alignment.CenterStart,
            ) { Text("Remove", color = MaterialTheme.colorScheme.onErrorContainer) }
        },
    ) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).clickable { toggle(item) }.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = item.done, onCheckedChange = { toggle(item) })
            Text(
                item.text,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private fun toggle(item: ShopItem) = edit { d -> d.copy(shopping = d.shopping.map { if (it.id == item.id) it.copy(done = !it.done) else it }) }

// ---------- Recipes ----------

@Composable
private fun Recipes(data: HomeData, onOpen: (String) -> Unit) {
    var typing by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val shown = data.recipes
        .filter { search.isBlank() || it.name.contains(search.trim(), ignoreCase = true) }
        .sortedBy { it.name.lowercase() }

    LazyColumn(Modifier.fillMaxSize()) {
        item { RecipeImporter(onImported = onOpen, onTypeIn = { typing = true }) }
        if (data.recipes.size > 6) item {
            TextIn("Search recipes", search, { search = it }, Modifier.padding(horizontal = 16.dp))
        }
        if (data.recipes.isEmpty()) item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Hint("Paste a link from a recipe site, or share a recipe page from Chrome to Home Base. The ingredients and method are saved here, so the recipe is always to hand.")
            }
        }
        items(shown, key = { it.id }) { r ->
            SectionCard(r.name, modifier = Modifier.clickable { onOpen(r.id) }) {
                val ingredients = if (r.ingredients.isEmpty()) "" else "${r.ingredients.size} ingredients"
                val meta = listOf(r.time, r.serves, ingredients).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (typing) RecipeEditor(Recipe(name = ""), isNew = true, onDismiss = { typing = false })
}

@Composable
private fun RecipeImporter(onImported: (String) -> Unit, onTypeIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun startImport() = scope.launch {
        busy = true
        error = null
        try {
            onImported(saveRecipe(RecipeImport.fetch(link.trim())))
            link = ""
        } catch (e: RecipeImport.ImportError) {
            error = e.message
        }
        busy = false
    }
    Column(Modifier.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = link, onValueChange = { link = it }, modifier = Modifier.weight(1f), singleLine = true,
                placeholder = { Text("Paste a recipe link") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (link.isNotBlank()) startImport() }),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { startImport() }, enabled = link.isNotBlank() && !busy) { Text("Import") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
        error?.let { Hint(it) }
        TextButton(onClick = onTypeIn) { Text("Or type one in") }
    }
}

@Composable
private fun RecipeView(recipe: Recipe, data: HomeData, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    var picked by remember(recipe.id) { mutableStateOf(emptySet<Int>()) }
    var message by remember { mutableStateOf<String?>(null) }
    fun toggle(i: Int) {
        picked = if (i in picked) picked - i else picked + i
        message = null
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text("‹ Recipes") }
                Spacer(Modifier.weight(1f))
                if (recipe.link.isNotBlank()) {
                    TextButton(onClick = { ctx.openLink(recipe.link) }) { Text("Open page") }
                }
                TextButton(onClick = { editing = true }) { Text("Edit") }
            }
            Text(recipe.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 20.dp))
            val meta = listOf(recipe.time, recipe.serves).filter { it.isNotBlank() }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(meta, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            }
        }
        if (recipe.ingredients.isNotEmpty()) item {
            SectionCard("Ingredients") {
                Hint("Tick what you need to buy.")
                recipe.ingredients.forEachIndexed { i, ingredient ->
                    Row(Modifier.fillMaxWidth().clickable { toggle(i) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = i in picked, onCheckedChange = { toggle(i) })
                        Text(ingredient)
                    }
                }
                FilledTonalButton(
                    onClick = {
                        val add = data.notOnList(picked.sorted().map { recipe.ingredients[it] })
                        edit { d -> d.addShopping(add) }
                        message = if (add.isEmpty()) "Already on the shopping list." else "Added ${add.size} to the shopping list."
                        picked = emptySet()
                    },
                    enabled = picked.isNotEmpty(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) { Text(if (picked.isEmpty()) "Add to shopping list" else "Add ${picked.size} to shopping list") }
                message?.let { Hint(it) }
            }
        }
        if (recipe.steps.isNotEmpty()) item {
            SectionCard("Method") {
                recipe.steps.forEachIndexed { i, step ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Text("${i + 1}.", fontWeight = FontWeight.Bold, modifier = Modifier.width(32.dp))
                        Text(step)
                    }
                }
            }
        }
        if (recipe.notes.isNotBlank()) item { SectionCard("Notes") { Text(recipe.notes) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (editing) RecipeEditor(recipe, isNew = false, onDismiss = { editing = false })
}

@Composable
fun RecipeEditor(initial: Recipe, isNew: Boolean, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var ingredients by remember { mutableStateOf(initial.ingredients.joinToString("\n")) }
    var steps by remember { mutableStateOf(initial.steps.joinToString("\n")) }
    var time by remember { mutableStateOf(initial.time) }
    var serves by remember { mutableStateOf(initial.serves) }
    var link by remember { mutableStateOf(initial.link) }
    var notes by remember { mutableStateOf(initial.notes) }
    fun lines(text: String) = text.lines().map { it.trim().removePrefix("-").removePrefix("•").trim() }.filter { it.isNotEmpty() }
    EditorDialog(
        if (isNew) "New recipe" else "Edit recipe",
        onDismiss = onDismiss,
        onSave = if (name.isNotBlank()) {
            {
                val r = initial.copy(
                    name = name.trim(), ingredients = lines(ingredients), steps = lines(steps),
                    time = time.trim(), serves = serves.trim(), link = link.trim(), notes = notes.trim(),
                )
                edit { d -> d.copy(recipes = if (isNew) d.recipes + r else d.recipes.map { if (it.id == r.id) r else it }) }
                onDismiss()
            }
        } else null,
        onDelete = if (isNew) null else ({
            edit { d -> d.copy(recipes = d.recipes.filterNot { it.id == initial.id }) }
            onDismiss()
        }),
    ) {
        TextIn("Name", name, { name = it })
        TextIn("Ingredients (one per line)", ingredients, { ingredients = it }, singleLine = false, minLines = 4)
        TextIn("Method (one step per line)", steps, { steps = it }, singleLine = false, minLines = 4)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextIn("Time", time, { time = it }, Modifier.weight(1f))
            TextIn("Serves", serves, { serves = it }, Modifier.weight(1f))
        }
        TextIn("Link (optional)", link, { link = it })
        TextIn("Notes (optional)", notes, { notes = it }, singleLine = false, minLines = 2)
    }
}
