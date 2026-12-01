package com.yourstudio.lifeorganizer.tools

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.lifeorganizer.data.ClipEntity
import com.yourstudio.lifeorganizer.data.GroceryCategoryEntity
import com.yourstudio.lifeorganizer.data.GroceryItemEntity
import com.yourstudio.lifeorganizer.data.LifeDatabase
import com.yourstudio.lifeorganizer.data.ShoppingItemEntity
import com.yourstudio.lifeorganizer.data.ShoppingListEntity
import com.yourstudio.lifeorganizer.domain.ShoppingMath
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ================================================================ Shopping List

@HiltViewModel
class ShoppingViewModel @Inject constructor(private val db: LifeDatabase) : ViewModel() {
    /** Each list with its item count, purchased count and estimated total. */
    val lists = combine(db.shopping().lists(), db.shopping().allItems()) { lists, items ->
        val byList = items.groupBy { it.listId }
        lists.map { l -> val its = byList[l.id].orEmpty(); Triple(l, its, ShoppingMath.total(its.map { it.quantity to it.unitPrice })) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun items(listId: Long) = db.shopping().items(listId)
    fun addList(name: String, onCreated: (Long) -> Unit) = viewModelScope.launch { onCreated(db.shopping().insertList(ShoppingListEntity(name = name.trim(), createdAt = System.currentTimeMillis()))) }
    fun renameList(l: ShoppingListEntity, name: String) = viewModelScope.launch { db.shopping().updateList(l.copy(name = name.trim())) }
    fun deleteList(id: Long) = viewModelScope.launch { db.shopping().deleteList(id) }
    fun saveItem(i: ShoppingItemEntity) = viewModelScope.launch { db.shopping().upsertItem(i) }
    fun deleteItem(id: Long) = viewModelScope.launch { db.shopping().deleteItem(id) }
}

@Composable
internal fun ShoppingScreen(host: ToolHost, vm: ShoppingViewModel = hiltViewModel()) {
    val lists by vm.lists.collectAsStateWithLifecycle()
    var openId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(false) }
    val open = lists?.firstOrNull { it.first.id == openId }
    if (open != null) { ShoppingListDetail(open.first, vm, host, onBack = { openId = null }); return }

    WithFab("New list", onAdd = { creating = true }) {
        val all = lists ?: return@WithFab
        if (all.isEmpty()) { EmptyState("No shopping lists", "Make a list per shop or occasion, add items with quantities and prices, and see the estimated total.", icon = Icons.Outlined.ShoppingCart); return@WithFab }
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(all, key = { it.first.id }) { (l, items, total) ->
                PortfolioCard(Modifier.fillMaxWidth(), onClick = { openId = l.id }) {
                    Text(l.name, style = MaterialTheme.typography.titleSmall)
                    Text("${items.count { it.purchased }} of ${items.size} bought" + if (total.signum() > 0) " · est. ${NumberFormats.rupees(total)}" else "",
                        style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
            }
        }
    }
    if (creating) NameSheet("New shopping list", "List name", "", onDismiss = { creating = false }) { name -> vm.addList(name) { openId = it }; creating = false }
}

@Composable
private fun ShoppingListDetail(list: ShoppingListEntity, vm: ShoppingViewModel, host: ToolHost, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val items by remember(list.id) { vm.items(list.id) }.collectAsStateWithLifecycle(null)
    var editing by remember { mutableStateOf<ShoppingItemEntity?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val its = items.orEmpty()
    val total = ShoppingMath.total(its.map { it.quantity to it.unitPrice })
    val remaining = ShoppingMath.total(its.filter { !it.purchased }.map { it.quantity to it.unitPrice })

    WithFab("Add item", onAdd = { editing = ShoppingItemEntity(listId = list.id, name = "") }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "All lists") }
                    Text(list.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { renaming = true }) { Icon(Icons.Outlined.Edit, "Rename list") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.DeleteOutline, "Delete list") }
                }
            }
            item {
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Row { Text("Estimated total", Modifier.weight(1f)); Text(NumberFormats.rupees(total), style = MaterialTheme.typography.titleMedium.merge(NumericStyle)) }
                    Row { Text("Still to buy", Modifier.weight(1f), color = Portfolio.colors.textSecondary); Text(NumberFormats.rupees(remaining), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle)) }
                    Text("Items without a price aren't counted.", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
            }
            if (items != null && its.isEmpty()) item { Text("No items yet.", color = Portfolio.colors.textSecondary) }
            items(its, key = { it.id }) { i ->
                Surface(onClick = { editing = i }, shape = MaterialTheme.shapes.medium, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(i.purchased, { vm.saveItem(i.copy(purchased = it)) }, Modifier.semantics { contentDescription = if (i.purchased) "Mark ${i.name} not bought" else "Mark ${i.name} bought" })
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(i.name, textDecoration = if (i.purchased) TextDecoration.LineThrough else null, color = if (i.purchased) Portfolio.colors.textSecondary else Portfolio.colors.textPrimary)
                            Text("Qty ${i.quantity}" + (i.unitPrice.toBigDecimalOrNull()?.let { " × ${NumberFormats.rupees(it)}" } ?: ""), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                        }
                        i.unitPrice.toBigDecimalOrNull()?.let { Text(NumberFormats.rupees(it.multiply(ShoppingMath.quantity(i.quantity))), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle)) }
                    }
                }
            }
            if (its.isNotEmpty()) item {
                TertiaryButton("Share list", {
                    host.share(list.name + "\n" + its.joinToString("\n") { (if (it.purchased) "✓ " else "• ") + it.name + " (" + it.quantity + ")" } +
                        (if (total.signum() > 0) "\nEstimated total: ${NumberFormats.rupees(total)}" else ""), list.name)
                })
            }
        }
    }
    editing?.let { e ->
        var name by remember { mutableStateOf(e.name) }
        var qty by remember { mutableStateOf(e.quantity) }
        var price by remember { mutableStateOf(e.unitPrice) }
        BottomSheet({ editing = null }, if (e.id == 0L) "Add item" else "Edit item") {
            InputField(name, { name = it.take(80) }, "Item")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InputField(qty, { qty = it.take(20) }, "Quantity", Modifier.weight(1f), supporting = "e.g. 2 or 1.5 kg")
                NumberInput(price, { price = it }, "Price per unit", Modifier.weight(1f), prefix = "₹ ", supporting = "Optional")
            }
            PrimaryButton("Save", { vm.saveItem(e.copy(name = name.trim(), quantity = qty.trim().ifEmpty { "1" }, unitPrice = price.trim())); editing = null }, enabled = name.isNotBlank())
            if (e.id != 0L) SecondaryButton("Remove item", { vm.deleteItem(e.id); editing = null }, Modifier.fillMaxWidth(), icon = Icons.Outlined.DeleteOutline)
        }
    }
    if (renaming) NameSheet("Rename list", "List name", list.name, onDismiss = { renaming = false }) { vm.renameList(list, it); renaming = false }
    if (confirmDelete) ConfirmationDialog("Delete “${list.name}”?", "The list and all its items are deleted permanently.", "Delete", { vm.deleteList(list.id); onBack() }, { confirmDelete = false }, destructive = true)
}

@Composable
internal fun NameSheet(title: String, label: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    BottomSheet(onDismiss, title) {
        InputField(name, { name = it.take(60) }, label)
        PrimaryButton("Save", { onSave(name.trim()) }, enabled = name.isNotBlank())
    }
}

// ================================================================ Grocery Checklist

private val DefaultGroceryCategories = listOf("Vegetables", "Fruits", "Dairy", "Grains & pulses", "Spices", "Snacks", "Household", "Personal care")

@HiltViewModel
class GroceryViewModel @Inject constructor(private val db: LifeDatabase) : ViewModel() {
    init {
        // First run: seed the default categories (users can add and remove their own).
        viewModelScope.launch {
            if (db.grocery().categoryCount() == 0) db.grocery().addCategories(DefaultGroceryCategories.mapIndexed { i, n -> GroceryCategoryEntity(n, i) })
        }
    }
    val categories = db.grocery().categories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val items = db.grocery().items().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val staples = db.grocery().staples().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String, category: String) = viewModelScope.launch { db.grocery().addItem(name.trim(), category) }
    fun toggle(i: GroceryItemEntity) = viewModelScope.launch { db.grocery().upsertItem(i.copy(checked = !i.checked)) }
    fun delete(id: Long) = viewModelScope.launch { db.grocery().deleteItem(id) }
    fun clearChecked() = viewModelScope.launch { db.grocery().clearChecked() }
    fun forgetStaple(name: String) = viewModelScope.launch { db.grocery().deleteStaple(name) }
    fun addCategory(name: String, position: Int) = viewModelScope.launch { db.grocery().addCategories(listOf(GroceryCategoryEntity(name.trim(), position))) }
    /** Removing a category moves its items to "Other" so nothing is lost. */
    fun deleteCategory(name: String) = viewModelScope.launch {
        db.grocery().moveCategory(name, "Other"); db.grocery().addCategories(listOf(GroceryCategoryEntity("Other", 999))); db.grocery().deleteCategory(name)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun GroceryScreen(host: ToolHost, vm: GroceryViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val staples by vm.staples.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var managing by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val cats = categories.map { it.name }
    LaunchedEffect(cats) { if (category == null || category !in cats) category = cats.firstOrNull() }
    val its = items.orEmpty()
    val onList = its.filter { !it.checked }.map { it.name.lowercase() }.toSet()

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InputField(name, { name = it.take(60) }, "Add grocery item", Modifier.weight(1f), onImeAction = { if (name.isNotBlank() && category != null) { vm.add(name, category!!); name = "" } })
                TertiaryButton("Add", { if (name.isNotBlank() && category != null) { vm.add(name, category!!); name = "" } })
            }
        }
        if (cats.isNotEmpty()) item { ChipPicker(cats, category, { it }, { category = it }) }
        item { TertiaryButton("Manage categories", { managing = true }) }
        val quick = staples.filter { it.name.lowercase() !in onList }.take(12)
        if (quick.isNotEmpty()) {
            item { SectionTitle("Frequently bought — tap to add") }
            item {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    quick.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AssistChip({ vm.add(s.name, s.category) }, label = { Text("+ " + s.name) })
                            IconButton(onClick = { vm.forgetStaple(s.name) }, modifier = Modifier.width(32.dp)) { Icon(Icons.Outlined.Close, "Stop suggesting ${s.name}", tint = Portfolio.colors.textSecondary) }
                        }
                    }
                }
            }
        }
        if (items != null && its.isEmpty()) item { EmptyState("Your checklist is empty", "Add items by category. Things you add often appear above for one-tap adding.") }
        val grouped = its.groupBy { it.category }
        (cats + grouped.keys.filter { it !in cats }).filter { grouped[it] != null }.forEach { cat ->
            val group = grouped.getValue(cat)
            item(key = "h-$cat") { SectionTitle("$cat  (${group.count { !it.checked }} left)") }
            items(group, key = { it.id }) { i ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(i.checked, { vm.toggle(i) }, Modifier.semantics { contentDescription = if (i.checked) "Uncheck ${i.name}" else "Check ${i.name}" })
                    Text(i.name, Modifier.weight(1f), textDecoration = if (i.checked) TextDecoration.LineThrough else null, color = if (i.checked) Portfolio.colors.textSecondary else Portfolio.colors.textPrimary)
                    IconButton(onClick = { vm.delete(i.id) }) { Icon(Icons.Outlined.DeleteOutline, "Remove ${i.name}") }
                }
            }
        }
        if (its.any { it.checked }) item { TertiaryButton("Clear checked items", { confirmClear = true }) }
    }
    if (managing) {
        var newCat by remember { mutableStateOf("") }
        BottomSheet({ managing = false }, "Categories") {
            cats.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c, Modifier.weight(1f))
                    if (c != "Other") IconButton(onClick = { vm.deleteCategory(c) }) { Icon(Icons.Outlined.DeleteOutline, "Delete category $c") }
                }
            }
            InfoBanner("Deleting a category moves its items to “Other”.")
            Row(verticalAlignment = Alignment.CenterVertically) {
                InputField(newCat, { newCat = it.take(30) }, "New category", Modifier.weight(1f))
                TertiaryButton("Add", { if (newCat.isNotBlank() && cats.none { it.equals(newCat.trim(), true) }) { vm.addCategory(newCat, cats.size); newCat = "" } })
            }
        }
    }
    if (confirmClear) ConfirmationDialog("Clear checked items?", "Checked items are removed from the checklist. Frequently bought items stay as suggestions.", "Clear", vm::clearChecked, { confirmClear = false })
    @Suppress("UNUSED_EXPRESSION") host
}

// ================================================================ Clipboard Manager

@HiltViewModel
class ClipsViewModel @Inject constructor(private val db: LifeDatabase) : ViewModel() {
    val query = MutableStateFlow("")
    val clips = combine(db.clips().all(), query) { all, q -> if (q.isBlank()) all else all.filter { it.text.contains(q, true) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Returns false if the same text is already saved. */
    fun add(text: String, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(db.clips().insert(ClipEntity(text = text, createdAt = System.currentTimeMillis())) != -1L)
    }
    fun toggleFavorite(c: ClipEntity) = viewModelScope.launch { db.clips().update(c.copy(favorite = !c.favorite)) }
    fun update(c: ClipEntity, text: String) = viewModelScope.launch { runCatching { db.clips().update(c.copy(text = text)) } }
    fun delete(id: Long) = viewModelScope.launch { db.clips().delete(id) }
    fun clearNonFavorites() = viewModelScope.launch { db.clips().clearNonFavorites() }
}

/**
 * Reads the clipboard only when the user taps "Save what I copied" while the app is open.
 * Android 10+ blocks background clipboard access, and this app never monitors it.
 */
internal fun readClipboard(context: Context): String? =
    context.getSystemService<ClipboardManager>()?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }

@Composable
internal fun ClipboardScreen(host: ToolHost, vm: ClipsViewModel = hiltViewModel()) {
    val clips by vm.clips.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ClipEntity?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    WithFab("Type a snippet", onAdd = { adding = true }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                PrimaryButton("Save what I copied", icon = Icons.Outlined.ContentPaste, onClick = {
                    val t = readClipboard(context)
                    if (t == null) host.toast("The clipboard is empty") else vm.add(t) { added -> host.toast(if (added) "Saved" else "Already saved") }
                })
            }
            item { InfoBanner("Life Organizer never reads your clipboard in the background — only when you tap the button above.") }
            item { SearchBar(query, { vm.query.value = it }, placeholder = "Search snippets") }
            val list = clips
            if (list != null && list.isEmpty()) item { EmptyState(if (query.isBlank()) "No saved snippets" else "No matches", "Save text you copy often — addresses, account names, templates — and copy it back with one tap.") }
            items(list.orEmpty(), key = { it.id }) { c ->
                Surface(onClick = { host.copy("Snippet", c.text) }, shape = MaterialTheme.shapes.medium, color = Portfolio.colors.surface, border = BorderStroke(1.dp, Portfolio.colors.border)) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                            Text(c.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Text("Tap to copy · ${ago(c.createdAt)}", style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
                        }
                        IconButton(onClick = { vm.toggleFavorite(c) }) {
                            Icon(if (c.favorite) Icons.Filled.Star else Icons.Outlined.StarOutline, if (c.favorite) "Remove from favourites" else "Add to favourites",
                                tint = if (c.favorite) Portfolio.colors.warning else Portfolio.colors.textSecondary)
                        }
                        IconButton(onClick = { editing = c }) { Icon(Icons.Outlined.Edit, "Edit snippet") }
                        IconButton(onClick = { vm.delete(c.id) }) { Icon(Icons.Outlined.DeleteOutline, "Delete snippet") }
                    }
                }
            }
            if (list?.any { !it.favorite } == true) item { TertiaryButton("Delete all except favourites", { confirmClear = true }) }
        }
    }
    if (adding) {
        var text by remember { mutableStateOf("") }
        BottomSheet({ adding = false }, "New snippet") {
            InputField(text, { text = it.take(5000) }, "Text", singleLine = false, minLines = 3)
            PrimaryButton("Save", { vm.add(text.trim()) { ok -> host.toast(if (ok) "Saved" else "Already saved") }; adding = false }, enabled = text.isNotBlank())
        }
    }
    editing?.let { c ->
        var text by remember(c.id) { mutableStateOf(c.text) }
        BottomSheet({ editing = null }, "Edit snippet") {
            InputField(text, { text = it.take(5000) }, "Text", singleLine = false, minLines = 3)
            PrimaryButton("Save", { vm.update(c, text.trim()); editing = null }, enabled = text.isNotBlank())
        }
    }
    if (confirmClear) ConfirmationDialog("Delete snippets?", "All snippets except favourites are deleted permanently.", "Delete", vm::clearNonFavorites, { confirmClear = false }, destructive = true)
}
