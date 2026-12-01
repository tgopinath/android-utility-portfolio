package com.yourstudio.homeassistant.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.InventoryItemEntity
import com.yourstudio.homeassistant.data.PlantEntity
import com.yourstudio.homeassistant.data.PlantWateringEntity
import com.yourstudio.homeassistant.domain.InventoryMath
import com.yourstudio.homeassistant.domain.Num
import com.yourstudio.homeassistant.domain.PlantMath
import com.yourstudio.homeassistant.reminders.HomeReminderGate
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.TimeField
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

// ================================================================ Home Inventory

@HiltViewModel
class InventoryViewModel @Inject constructor(private val db: HomeDatabase) : ViewModel() {
    val items = db.dao().items().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun save(i: InventoryItemEntity) = viewModelScope.launch { db.dao().upsertItem(i) }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteItem(id) }
}

internal fun InventoryItemEntity.searchable() = InventoryMath.Searchable(name, category, location, notes, warrantyRef)

/** Plain-text list for insurance or moving, grouped by location. */
internal fun inventoryText(items: List<InventoryItemEntity>): String = items.groupBy { it.location.ifBlank { "No location" } }.toSortedMap().entries
    .joinToString("\n\n") { (loc, list) ->
        loc + "\n" + list.joinToString("\n") { i ->
            "• ${i.name}" + (if (i.quantity != 1) " ×${i.quantity}" else "") + " (${i.category})" +
                (i.purchaseDate?.let { " · bought ${LocalDate.parse(it).format(MediumDate)}" } ?: "") +
                (if (i.warrantyRef.isNotBlank()) " · ref ${i.warrantyRef}" else "")
        }
    }

@Composable
internal fun InventoryScreen(host: ToolHost, vm: InventoryViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var location by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<InventoryItemEntity?>(null) }
    val all = items.orEmpty()
    val categories = all.map { it.category }.distinct().sorted()
    val locations = all.map { it.location }.filter { it.isNotBlank() }.distinct().sorted()
    val shown = all.filter { InventoryMath.matches(it.searchable(), query, category, location) }

    WithFab("Add item", { editing = InventoryItemEntity(name = "", category = InventoryMath.defaultCategories.first(), createdAt = System.currentTimeMillis()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (items != null && all.isEmpty()) {
                item { EmptyState("Nothing recorded yet", "Keep a list of what you own and where it is — handy for insurance, moving and warranty claims.", icon = Icons.Outlined.Inventory2) }
                return@LazyColumn
            }
            item { SearchBar(query, { query = it }, placeholder = "Search items, places, notes") }
            if (categories.size > 1) item { ChipPicker(listOf<String?>(null) + categories, category, { it ?: "All" }, { category = it }) }
            if (locations.size > 1) item {
                DropdownPicker(listOf<String?>(null) + locations, location, "Location", { it ?: "All locations" }, { location = it })
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${shown.size} of ${all.size} items · ${shown.sumOf { it.quantity }} pieces", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                    TertiaryButton("Share list", { host.share(inventoryText(shown), "Home inventory") })
                }
            }
            if (shown.isEmpty()) item { Text("No items match.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary) }
            items(shown, key = { it.id }) { i ->
                ItemCard({ editing = i }) {
                    TitleBlock(i.name + if (i.quantity != 1) " ×${i.quantity}" else "",
                        listOfNotNull(
                            listOf(i.category, i.location).filter { it.isNotBlank() }.joinToString(" · "),
                            i.purchaseDate?.let { "Bought " + LocalDate.parse(it).format(MediumDate) },
                            i.warrantyRef.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                        ).joinToString("\n"))
                }
            }
        }
    }
    editing?.let { e -> InventoryEditor(e, InventoryMath.defaultCategories.union(categories).toList(), locations, { vm.save(it); editing = null }, { vm.delete(it.id); editing = null }, { editing = null }) }
}

@Composable
private fun InventoryEditor(i: InventoryItemEntity, categories: List<String>, locations: List<String>, onSave: (InventoryItemEntity) -> Unit, onDelete: (InventoryItemEntity) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(i.name) }
    var category by remember { mutableStateOf(i.category) }
    var qty by remember { mutableStateOf(i.quantity.toString()) }
    var hasDate by remember { mutableStateOf(i.purchaseDate != null) }
    var date by remember { mutableStateOf(i.purchaseDate?.let(LocalDate::parse) ?: LocalDate.now()) }
    var location by remember { mutableStateOf(i.location) }
    var ref by remember { mutableStateOf(i.warrantyRef) }
    var notes by remember { mutableStateOf(i.notes) }
    var confirmDelete by remember { mutableStateOf(false) }
    val q = qty.toIntOrNull()
    BottomSheet(onDismiss, if (i.id == 0L) "Add item" else "Edit item") {
        InputField(name, { name = it }, "Item name")
        InputField(category, { category = it }, "Category")
        ChipPicker(categories, category, { it }, { category = it })
        NumberInput(qty, { qty = it }, "Quantity", allowDecimal = false, error = if (q != null && q !in 1..9999) "1 to 9999" else null)
        InputField(location, { location = it }, "Location", supporting = "Room, cupboard or box")
        if (locations.isNotEmpty()) ChipPicker(locations, location, { it }, { location = it })
        SwitchRow("Purchase date", hasDate, { hasDate = it })
        if (hasDate) DateField(date, { date = it }, "Bought on", error = if (date.isAfter(LocalDate.now())) "In the future" else null)
        InputField(ref, { ref = it }, "Warranty reference", supporting = "Serial or invoice number, or where the warranty card is")
        InputField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
        PrimaryButton("Save", {
            onSave(i.copy(name = name.trim(), category = category.trim().ifBlank { "Other" }, quantity = q!!, purchaseDate = if (hasDate) date.toString() else null,
                location = location.trim(), warrantyRef = ref.trim(), notes = notes.trim()))
        }, enabled = name.isNotBlank() && q != null && q in 1..9999 && !(hasDate && date.isAfter(LocalDate.now())))
        if (i.id != 0L) SecondaryButton("Delete item", { confirmDelete = true }, Modifier.fillMaxWidth())
    }
    if (confirmDelete) ConfirmationDialog("Delete ${i.name}?", "It's removed from your inventory.", "Delete", { onDelete(i) }, { confirmDelete = false }, destructive = true)
}

// ================================================================ Plant Watering Reminder

data class PlantRow(val plant: PlantEntity, val dates: List<LocalDate>) {
    val last: LocalDate? get() = dates.firstOrNull()
}

@HiltViewModel
class PlantViewModel @Inject constructor(private val db: HomeDatabase, private val gate: HomeReminderGate) : ViewModel() {
    val plants = combine(db.dao().plants(), db.dao().waterings()) { plants, waterings ->
        val by = waterings.groupBy({ it.plantId }, { LocalDate.parse(it.date) })
        plants.map { PlantRow(it, by[it.id].orEmpty().sortedDescending()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(p: PlantEntity, lastWatered: LocalDate?) = viewModelScope.launch {
        val id = db.dao().upsertPlant(p).let { if (p.id != 0L) p.id else it }
        if (lastWatered != null) db.dao().water(PlantWateringEntity(plantId = id, date = lastWatered.toString(), at = System.currentTimeMillis()))
        db.dao().plant(id)?.let { gate.syncPlant(it) }
    }
    fun water(p: PlantEntity, date: LocalDate = LocalDate.now()) = viewModelScope.launch {
        db.dao().water(PlantWateringEntity(plantId = p.id, date = date.toString(), at = System.currentTimeMillis())); gate.syncPlant(p)
    }
    fun unwater(p: PlantEntity, date: LocalDate) = viewModelScope.launch { db.dao().unwater(p.id, date.toString()); gate.syncPlant(p) }
    fun delete(p: PlantEntity) = viewModelScope.launch { gate.cancelPlant(p.id); db.dao().deletePlant(p.id) }
}

@Composable
internal fun PlantScreen(host: ToolHost, vm: PlantViewModel = hiltViewModel(), prefs: PrefsViewModel = hiltViewModel()) {
    val plants by vm.plants.collectAsStateWithLifecycle()
    val use24 by prefs.use24h.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PlantEntity?>(null) }
    var details by remember { mutableStateOf<Long?>(null) }
    val today = LocalDate.now()
    val rows = plants.orEmpty().map { it to PlantMath.next(it.last, it.plant.everyDays, today) }.sortedBy { it.second }

    WithFab("Add plant", { editing = PlantEntity(name = "", everyDays = 3, createdAt = System.currentTimeMillis()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (plants != null && rows.isEmpty()) {
                item { EmptyState("No plants yet", "Add your plants and how often they need water. You'll get a reminder on the day.", icon = Icons.Outlined.LocalFlorist) }
                return@LazyColumn
            }
            if (rows.any { it.first.plant.remind }) item { NotificationsOffCard("watering reminders") }
            items(rows, key = { it.first.plant.id }) { (r, next) ->
                val days = PlantMath.daysUntil(next, today)
                val wateredToday = r.last == today
                ItemCard({ details = r.plant.id }, highlight = days <= 0 && !wateredToday) {
                    TitleBlock(r.plant.name,
                        "Every ${r.plant.everyDays} day${if (r.plant.everyDays == 1) "" else "s"} · " + (r.last?.let { "watered ${it.label(today).lowercase()}" } ?: "not watered yet") +
                            "\n" + if (wateredToday) "Done for today" else PlantMath.label(days),
                        subtitleColor = when { wateredToday -> Portfolio.colors.successText; days < 0 -> Portfolio.colors.errorText; days == 0L -> Portfolio.colors.warningText; else -> Portfolio.colors.textSecondary })
                    if (wateredToday) TertiaryButton("Undo", { vm.unwater(r.plant, today) }) else TertiaryButton("Watered", { vm.water(r.plant) })
                }
            }
        }
    }
    details?.let { id -> plants.orEmpty().firstOrNull { it.plant.id == id } }?.let { r ->
        BottomSheet({ details = null }, r.plant.name) {
            val next = PlantMath.next(r.last, r.plant.everyDays, today)
            Text("Every ${r.plant.everyDays} days · next: ${next.label(today)}" + if (r.plant.remind) " · reminder at ${com.yourstudio.shared.designsystem.component.formatTime(LocalTime.parse(r.plant.remindAt), use24)}" else "",
                style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            if (r.plant.notes.isNotBlank()) Text(r.plant.notes, style = MaterialTheme.typography.bodyMedium)
            SectionTitle("History")
            PlantMath.averageInterval(r.dates)?.let { Text("On average every ${Num.format(it, 1)} days", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary) }
            if (r.dates.isEmpty()) Text("No waterings recorded.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary)
            r.dates.take(15).forEach { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d.label(today), Modifier.weight(1f).padding(vertical = 4.dp), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = { vm.unwater(r.plant, d) }) { Icon(Icons.Outlined.Close, "Remove watering on ${d.format(MediumDate)}") }
                }
            }
            var past by remember { mutableStateOf(today.minusDays(1)) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField(past, { past = it }, "Watered on another day", Modifier.weight(1f))
                TertiaryButton("Add", { if (!past.isAfter(today)) vm.water(r.plant, past) })
            }
            SecondaryButton("Edit plant", { editing = r.plant; details = null }, Modifier.fillMaxWidth())
        }
    }
    editing?.let { p -> PlantEditor(p, use24, { pl, last -> vm.save(pl, last); editing = null }, { vm.delete(it); editing = null }, { editing = null }) }
}

@Composable
private fun PlantEditor(p: PlantEntity, use24: Boolean, onSave: (PlantEntity, LocalDate?) -> Unit, onDelete: (PlantEntity) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var every by remember { mutableStateOf(p.everyDays.toString()) }
    var remind by remember { mutableStateOf(p.remind) }
    var at by remember { mutableStateOf(runCatching { LocalTime.parse(p.remindAt) }.getOrDefault(LocalTime.of(9, 0))) }
    var notes by remember { mutableStateOf(p.notes) }
    var setLast by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(LocalDate.now()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val askPermission = rememberReminderPermission("Home & Daily reminds you on the day each plant needs water.")
    val e = every.toIntOrNull()
    BottomSheet(onDismiss, if (p.id == 0L) "Add plant" else "Edit plant") {
        InputField(name, { name = it }, "Plant name", supporting = "e.g. Balcony tulsi, living-room monstera")
        NumberInput(every, { every = it }, "Water every", suffix = "days", allowDecimal = false, error = if (e != null && e !in 1..365) "1 to 365 days" else null)
        ChipPicker(listOf(1, 2, 3, 7, 14), e, { if (it == 1) "Daily" else "$it days" }, { every = it.toString() })
        SwitchRow(if (p.id == 0L) "Set when it was last watered" else "Record a watering", setLast, { setLast = it })
        if (setLast) DateField(last, { last = it }, "Last watered", error = if (last.isAfter(LocalDate.now())) "In the future" else null)
        SwitchRow("Remind me", remind, { remind = it; askPermission(it) }, supporting = "Daily until it's watered")
        if (remind) TimeField(at, { at = it }, "Reminder time", use24)
        InputField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2, supporting = "Light, soil, fertiliser…")
        PrimaryButton("Save", {
            onSave(p.copy(name = name.trim(), everyDays = e!!, remind = remind, remindAt = HomeReminderGate.slot(at), notes = notes.trim()), if (setLast) last else null)
        }, enabled = name.isNotBlank() && e != null && e in 1..365 && !(setLast && last.isAfter(LocalDate.now())))
        if (p.id != 0L) SecondaryButton("Delete plant", { confirmDelete = true }, Modifier.fillMaxWidth())
    }
    if (confirmDelete) ConfirmationDialog("Delete ${p.name}?", "Its watering history and reminder are deleted too.", "Delete", { onDelete(p) }, { confirmDelete = false }, destructive = true)
}

