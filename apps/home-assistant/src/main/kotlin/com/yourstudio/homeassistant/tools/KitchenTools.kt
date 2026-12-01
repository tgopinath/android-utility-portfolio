package com.yourstudio.homeassistant.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableLongStateOf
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
import com.yourstudio.homeassistant.data.RecipeEntity
import com.yourstudio.homeassistant.data.RecipeIngredientEntity
import com.yourstudio.homeassistant.domain.CookUnit
import com.yourstudio.homeassistant.domain.CookingMath
import com.yourstudio.homeassistant.domain.Ingredient
import com.yourstudio.homeassistant.domain.MeasureSystem
import com.yourstudio.homeassistant.domain.Num
import com.yourstudio.homeassistant.domain.RecipeMath
import com.yourstudio.homeassistant.domain.TempMath
import com.yourstudio.homeassistant.domain.TempUnit
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.NumericStyle
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

// ================================================================ Cooking Measurement Converter

private enum class ConvTab(val label: String) { Units("Weight & volume"), Temp("Oven temperature") }

/** Ingredient choice for weight↔volume: none, a listed one, or a density the user types. */
private sealed interface DensityChoice {
    val label: String
    data object None : DensityChoice { override val label = "Not needed / not chosen" }
    data class Listed(val i: Ingredient) : DensityChoice { override val label = i.name }
    data object Custom : DensityChoice { override val label = "Custom (g per ml)" }
}

@Composable
internal fun CookingConverterScreen(host: ToolHost) {
    var tab by rememberSaveable { mutableStateOf(ConvTab.Units) }
    ToolBody("Convert kitchen measurements. Weight ↔ volume depends on the ingredient — a cup of flour weighs far less than a cup of sugar.") {
        SegmentedPicker(ConvTab.entries, tab, { it.label }, { tab = it })
        when (tab) {
            ConvTab.Units -> UnitConverter(host)
            ConvTab.Temp -> TempConverter(host)
        }
    }
}

@Composable
private fun UnitConverter(host: ToolHost) {
    var amount by rememberSaveable { mutableStateOf("1") }
    var from by rememberSaveable { mutableStateOf(CookUnit.CUP) }
    var to by rememberSaveable { mutableStateOf(CookUnit.G) }
    var system by rememberSaveable { mutableStateOf(MeasureSystem.US) }
    var choice by remember { mutableStateOf<DensityChoice>(DensityChoice.Listed(CookingMath.ingredients.first { it.name.startsWith("All-purpose") })) }
    var custom by rememberSaveable { mutableStateOf("") }
    val value = Num.parse(amount)
    val crossKind = from.kind != to.kind
    val density = when (val c = choice) { is DensityChoice.Listed -> c.i.gramsPerMl; DensityChoice.Custom -> Num.parse(custom); DensityChoice.None -> null }

    NumberInput(amount, { amount = it }, "Amount")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        DropdownPicker(CookUnit.entries, from, "From", { "${it.label} (${it.symbol})" }, { from = it }, Modifier.weight(1f))
        TertiaryButton("⇄", { val f = from; from = to; to = f }, Modifier.width(56.dp))
        DropdownPicker(CookUnit.entries, to, "To", { "${it.label} (${it.symbol})" }, { to = it }, Modifier.weight(1f))
    }
    if (setOf(from, to).any { it == CookUnit.TSP || it == CookUnit.TBSP || it == CookUnit.CUP })
        SegmentedPicker(MeasureSystem.entries, system, { it.label }, { system = it })
    if (crossKind) {
        DropdownPicker(listOf<DensityChoice>(DensityChoice.None) + CookingMath.ingredients.map { DensityChoice.Listed(it) } + DensityChoice.Custom,
            choice, "Ingredient", { it.label }, { choice = it })
        if (choice == DensityChoice.Custom) NumberInput(custom, { custom = it }, "Density", suffix = "g per ml", supporting = "Weigh a known volume: grams ÷ millilitres")
    }

    val result = value?.let { CookingMath.convert(it, from, to, system, density) }
    when {
        value == null -> Unit
        crossKind && density == null -> InfoBanner("Pick an ingredient to convert between weight and volume. Every ingredient has a different weight per cup.", tone = BannerTone.Warning)
        result != null -> {
            val sameKindAll = CookUnit.entries.filter { it.kind == to.kind && it != to }
            val text = "${Num.format(value, 3)} ${from.symbol} = ${Num.format(result, 3)} ${to.symbol}"
            ResultCard(
                lines = listOf(ResultLine("${Num.format(value, 3)} ${from.symbol}" + if (crossKind) " of ${(choice as? DensityChoice.Listed)?.i?.name?.lowercase() ?: "ingredient"}" else "", "${Num.format(result, 3)} ${to.symbol}", emphasized = true)) +
                    sameKindAll.mapNotNull { u -> CookingMath.convert(value, from, u, system, density)?.let { ResultLine(u.label, "${Num.format(it, 3)} ${u.symbol}") } },
                note = buildString {
                    if (crossKind) append("Approximate: depends on how the cup is filled, sifting and brand. Weigh for baking accuracy. ")
                    if (setOf(from, to).any { it == CookUnit.TSP || it == CookUnit.TBSP || it == CookUnit.CUP }) append("Using ${system.label.lowercase()}: 1 cup = ${Num.format(CookUnit.CUP.toBase(system), 1)} ml.")
                }.ifBlank { null },
                onCopy = { host.copy("Conversion", text) },
            )
        }
    }
}

@Composable
private fun TempConverter(host: ToolHost) {
    var value by rememberSaveable { mutableStateOf("180") }
    var unit by rememberSaveable { mutableStateOf(TempUnit.C) }
    if (unit == TempUnit.GAS) {
        ChipPicker(listOf(0.25, 0.5, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 9.0, 10.0), Num.parse(value), { "Gas ${TempMath.gasLabel(it)}" }, { value = Num.format(it, 2) })
    } else NumberInput(value, { value = it }, "Temperature", suffix = unit.label, allowNegative = true)
    SegmentedPicker(TempUnit.entries, unit, { it.label }, { unit = it; if (it == TempUnit.GAS) value = "4" })
    val r = Num.parse(value)?.let { TempMath.all(it, unit) }
    if (r != null) {
        val (c, f, gas) = r
        ResultCard(
            lines = listOf(
                ResultLine("Celsius", "${Num.format(c, 0)} °C", emphasized = unit != TempUnit.C),
                ResultLine("Fahrenheit", "${Num.format(f, 0)} °F", emphasized = unit == TempUnit.C),
                ResultLine("Gas mark", gas?.let { "≈ ${TempMath.gasLabel(it)}" } ?: "Out of range"),
            ),
            note = "Fan (convection) ovens usually need about 20 °C less. Gas marks are the nearest setting.",
            onCopy = { host.copy("Temperature", "${Num.format(c, 0)} °C = ${Num.format(f, 0)} °F" + (gas?.let { " ≈ gas mark ${TempMath.gasLabel(it)}" } ?: "")) },
        )
    }
}

// ================================================================ Recipe Quantity Calculator

@HiltViewModel
class RecipeViewModel @Inject constructor(private val db: HomeDatabase) : ViewModel() {
    val recipes = db.dao().recipes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    suspend fun ingredients(id: Long) = db.dao().ingredients(id)
    fun save(r: RecipeEntity, items: List<RecipeIngredientEntity>, done: (Long) -> Unit = {}) = viewModelScope.launch {
        done(db.dao().saveRecipe(r.copy(updatedAt = System.currentTimeMillis()), items))
    }
    fun delete(id: Long) = viewModelScope.launch { db.dao().deleteRecipe(id) }
}

/** One editable ingredient row (amount kept as text while typing). */
private data class Draft(val name: String = "", val amount: String = "", val unit: String = "")

@Composable
internal fun RecipeScreen(host: ToolHost, vm: RecipeViewModel = hiltViewModel()) {
    val recipes by vm.recipes.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<RecipeEntity?>(null) }
    open?.let { r -> RecipeEditor(r, host, vm) { open = null }; return }
    WithFab("New recipe", { open = RecipeEntity(name = "", servings = 4.0, updatedAt = 0) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Scale any recipe to the number of servings you need. Save your recipes to scale them again later.", style = MaterialTheme.typography.bodyMedium, color = Portfolio.colors.textSecondary) }
            val list = recipes.orEmpty()
            if (recipes != null && list.isEmpty()) item { EmptyState("No recipes yet", "Add a recipe's ingredients once, then scale it for 2, 6 or 20 people.", icon = Icons.AutoMirrored.Outlined.MenuBook) }
            items(list, key = { it.id }) { r ->
                ItemCard({ open = r }) { TitleBlock(r.name, "Serves ${Num.format(r.servings, 1)}") }
            }
        }
    }
}

@Composable
private fun RecipeEditor(recipe: RecipeEntity, host: ToolHost, vm: RecipeViewModel, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var id by remember { mutableLongStateOf(recipe.id) }
    var name by remember { mutableStateOf(recipe.name) }
    var original by remember { mutableStateOf(Num.format(recipe.servings, 2)) }
    var desired by remember { mutableStateOf(Num.format(recipe.servings, 2)) }
    var notes by remember { mutableStateOf(recipe.notes) }
    val rows = remember { mutableStateListOf<Draft>() }
    var loaded by remember { mutableStateOf(recipe.id == 0L) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(recipe.id) {
        if (recipe.id != 0L) { rows.clear(); rows += vm.ingredients(recipe.id).map { Draft(it.name, it.amount?.let { a -> Num.format(a, 3) }.orEmpty(), it.unit) }; loaded = true }
        else if (rows.isEmpty()) rows += listOf(Draft(), Draft(), Draft())
    }
    if (!loaded) return
    val factor = RecipeMath.factor(Num.parse(original) ?: 0.0, Num.parse(desired) ?: 0.0)
    val filled = rows.filter { it.name.isNotBlank() }
    val scaledText = buildString {
        appendLine("${name.ifBlank { "Recipe" }} — serves ${desired.ifBlank { "?" }}")
        filled.forEach { d ->
            val a = Num.parse(d.amount)
            appendLine("• " + (if (a != null && factor != null) "${RecipeMath.formatAmount(a * factor)} ${d.unit} ".replace("  ", " ") else if (d.amount.isBlank()) "" else "${d.amount} ${d.unit} ") + d.name)
        }
    }.trim()

    ToolBody("Enter the recipe as written, then the servings you want. Amounts scale in proportion.") {
        TertiaryButton("← All recipes", onClose)
        InputField(name, { name = it }, "Recipe name")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(original, { original = it }, "Recipe serves", Modifier.weight(1f))
            NumberInput(desired, { desired = it }, "I need", Modifier.weight(1f), error = if (factor == null && desired.isNotBlank()) "More than 0" else null)
        }
        val base = Num.parse(original)
        if (base != null && base > 0) ChipPicker(listOf(0.5, 2.0, 3.0), factor, { "×${Num.format(it, 1)}" }, { desired = Num.format(base * it, 2) })

        SectionTitle("Ingredients")
        rows.forEachIndexed { i, d ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                NumberInput(d.amount, { rows[i] = d.copy(amount = it) }, "Qty", Modifier.weight(0.9f))
                InputField(d.unit, { rows[i] = d.copy(unit = it) }, "Unit", Modifier.weight(0.9f))
                InputField(d.name, { rows[i] = d.copy(name = it) }, "Ingredient", Modifier.weight(1.8f))
                IconButton(onClick = { rows.removeAt(i) }) { Icon(Icons.Outlined.Close, "Remove ingredient ${i + 1}") }
            }
        }
        TertiaryButton("Add ingredient", { rows += Draft() })
        Text("Leave quantity empty for “to taste”. Units are free text: g, cup, tsp, pcs…", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)

        if (factor != null && filled.isNotEmpty()) {
            SectionTitle("For ${desired} serving${if (Num.parse(desired) == 1.0) "" else "s"}")
            filled.forEach { d ->
                val a = Num.parse(d.amount)
                val scaled = a?.let { it * factor }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(d.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(scaled?.let { "${RecipeMath.formatAmount(it)} ${d.unit}" } ?: "to taste", style = MaterialTheme.typography.bodyLarge.merge(NumericStyle))
                }
                if (scaled != null && RecipeMath.needsRounding(scaled, d.unit))
                    Text("Round ${d.name.lowercase()} to a whole number (exactly ${Num.format(scaled, 2)}).", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.warningText)
            }
            InfoBanner("Cooking time, pan size, salt, spices and raising agents don't always scale in proportion — taste and check as you go.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Copy", { host.copy("Recipe", scaledText) }, Modifier.weight(1f))
                SecondaryButton("Share", { host.share(scaledText, name.ifBlank { "Recipe" }) }, Modifier.weight(1f))
            }
        }
        InputField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
        PrimaryButton(if (id == 0L) "Save recipe" else "Save changes", {
            vm.save(RecipeEntity(id = id, name = name.trim(), servings = Num.parse(original)!!, notes = notes.trim(), updatedAt = 0),
                filled.map { RecipeIngredientEntity(recipeId = 0, position = 0, name = it.name.trim(), amount = Num.parse(it.amount), unit = it.unit.trim()) }) { newId ->
                id = newId; host.toast("Recipe saved")
            }
        }, enabled = name.isNotBlank() && (Num.parse(original) ?: 0.0) > 0 && filled.isNotEmpty())
        if (id != 0L) SecondaryButton("Delete recipe", { confirmDelete = true }, Modifier.fillMaxWidth())
    }
    if (confirmDelete) ConfirmationDialog("Delete ${name.ifBlank { "this recipe" }}?", "This can't be undone.", "Delete", { vm.delete(id); onClose() }, { confirmDelete = false }, destructive = true)
}

