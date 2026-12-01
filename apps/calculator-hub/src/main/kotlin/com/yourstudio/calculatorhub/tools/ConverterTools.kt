package com.yourstudio.calculatorhub.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yourstudio.calculatorhub.domain.CurrencyMath
import com.yourstudio.calculatorhub.domain.UnitCategory
import com.yourstudio.calculatorhub.domain.UnitConverter
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.format.NumberFormats
import com.yourstudio.shared.core.validation.Validate
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.ErrorState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.ListRow
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.ResultCard
import com.yourstudio.shared.designsystem.component.ResultLine
import com.yourstudio.shared.designsystem.component.SearchBar
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.theme.Portfolio
import com.yourstudio.shared.designsystem.component.ToolBody
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- Unit converter

@Composable
internal fun UnitConverterScreen(host: ToolHost) {
    val p = host.restoredPayload.readPayload()
    var category by rememberSaveable { mutableStateOf(UnitCategory.valueOf(p.str("cat", UnitCategory.Length.name))) }
    val units = UnitConverter.units.getValue(category)
    var fromId by rememberSaveable { mutableStateOf(p.str("from", UnitConverter.defaults.getValue(category).first)) }
    var toId by rememberSaveable { mutableStateOf(p.str("to", UnitConverter.defaults.getValue(category).second)) }
    var value by rememberSaveable { mutableStateOf(p.str("value", "1")) }
    val from = units.firstOrNull { it.id == fromId } ?: units[0]
    val to = units.firstOrNull { it.id == toId } ?: units[1]

    val v = Validate.number(value, "value")
    val converted: Result<BigDecimal>? = v.value?.let { runCatching { UnitConverter.convert(category, it, from, to) } }

    ToolBody(host.tool.description) {
        DropdownPicker(UnitCategory.entries, category, "Category", { it.label }, {
            category = it; val (f, t) = UnitConverter.defaults.getValue(it); fromId = f; toId = t
        })
        NumberInput(value, { value = it }, "Value", allowNegative = category == UnitCategory.Temperature, suffix = from.symbol, error = v.error)
        DropdownPicker(units, from, "From", { "${it.label} (${it.symbol})" }, { fromId = it.id })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            IconButton(onClick = { val f = fromId; fromId = toId; toId = f }) { Icon(Icons.Outlined.SwapVert, "Swap units") }
        }
        DropdownPicker(units, to, "To", { "${it.label} (${it.symbol})" }, { toId = it.id })
        converted?.exceptionOrNull()?.let { InfoBanner(it.message ?: "Can't convert", tone = BannerTone.Error) }
        converted?.getOrNull()?.let { result ->
            val input = v.value!!
            val headline = "${UnitConverter.format(v.value!!)} ${from.symbol} = ${UnitConverter.format(result)} ${to.symbol}"
            val all = units.filter { it.id != from.id }.map { u -> ResultLine(u.label, "${UnitConverter.format(UnitConverter.convert(category, input, from, u))} ${u.symbol}") }
            val lines = listOf(ResultLine(to.label, "${UnitConverter.format(result)} ${to.symbol}", true)) + all.filter { it.label != to.label }
            ResultCard(lines, title = "${UnitConverter.format(input)} ${from.symbol} equals", onCopy = { host.copy("Conversion", headline) }, onShare = { host.share(headline) },
                note = when (category) {
                    UnitCategory.Volume -> "Cup, tablespoon and teaspoon use metric sizes (250, 15, 5 ml)."
                    UnitCategory.Data -> "kB/MB/GB are powers of 1000; KiB/MiB/GiB are powers of 1024 (what phones often show as 'GB')."
                    else -> null
                })
            SaveRow { host.saveToHistory(headline, category.label, payloadOf("cat" to category.name, "from" to from.id, "to" to to.id, "value" to value)) }
        }
    }
}

// ---------------------------------------------------------------- Currency

@Composable
internal fun CurrencyScreen(host: ToolHost, vm: ToolsViewModel = hiltViewModel()) {
    val cached by vm.cachedRates.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val error by vm.rateError.collectAsStateWithLifecycle()
    val p = host.restoredPayload.readPayload()
    var amount by rememberSaveable { mutableStateOf(p.str("amount", "1")) }
    var from by rememberSaveable { mutableStateOf(p.str("from", "USD")) }
    var to by rememberSaveable { mutableStateOf(p.str("to", "INR")) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) } // "from" | "to"

    val state = cached
    // Once the cache has loaded: download when it's empty or older than 6 hours.
    // Keyed on "loaded" too — an empty cache has fetchedAt == null both before and after
    // loading, so keying on fetchedAt alone would never fire for a first-time user.
    LaunchedEffect(state != null, state?.fetchedAt) {
        if (state != null && (state.fetchedAt == null || System.currentTimeMillis() - state.fetchedAt > 6 * 3_600_000L)) vm.refreshRates()
    }

    ToolBody(host.tool.description) {
        val table = state?.table
        when {
            state == null -> Unit
            table == null && refreshing -> Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Text("  Downloading exchange rates…") }
            table == null -> ErrorState("No exchange rates yet", error ?: "Connect to the internet once to download rates. They're then kept for offline use.", onRetry = vm::refreshRates)
            else -> {
                val v = Validate.nonNegative(amount, "amount", BigDecimal("1e15"))
                NumberInput(amount, { amount = it }, "Amount", suffix = from, error = v.error)
                CurrencyButton("From", from, table.names[from]) { picking = "from" }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    IconButton(onClick = { val f = from; from = to; to = f }) { Icon(Icons.Outlined.SwapVert, "Swap currencies") }
                }
                CurrencyButton("To", to, table.names[to]) { picking = "to" }
                val fr = table.perBase[from]; val tr = table.perBase[to]
                if (fr == null || tr == null) InfoBanner("This currency isn't in the latest rate table. Choose another.", tone = BannerTone.Error)
                else if (v.value != null) {
                    val result = CurrencyMath.convert(v.value!!, fr, tr)
                    val rate = CurrencyMath.rate(fr, tr)
                    val updated = state.fetchedAt?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) } ?: "—"
                    val lines = listOf(
                        ResultLine("${NumberFormats.decimal(v.value!!.toDouble(), 2)} $from =", "${money(result)} $to", true),
                        ResultLine("Rate", "1 $from = ${rate.setScale(6, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()} $to"),
                        ResultLine("Inverse", "1 $to = ${BigDecimal.ONE.divide(rate, 6, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()} $from"),
                        ResultLine("Rates dated", table.date),
                        ResultLine("Last updated", updated),
                    )
                    ResultCard(lines, onCopy = { host.copy("Currency", lines.text("Currency")) }, onShare = { host.share(lines.text("Currency conversion")) },
                        note = "Reference rates from the ${table.provider}, published once per working day. Banks and card networks charge different rates and fees.")
                    SaveRow { host.saveToHistory("${amount} $from = ${money(result)} $to (${table.date})", "Currency", payloadOf("amount" to amount, "from" to from, "to" to to)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SecondaryButton(if (refreshing) "Updating…" else "Update rates", vm::refreshRates, enabled = !refreshing, icon = Icons.Outlined.Refresh)
                }
                error?.let { InfoBanner("$it Showing saved rates from ${table.date}.", tone = BannerTone.Warning) }
            }
        }
    }

    val table = state?.table
    if (picking != null && table != null) {
        var query by rememberSaveable { mutableStateOf("") }
        BottomSheet(onDismiss = { picking = null }, title = "Choose currency") {
            SearchBar(query, { query = it }, placeholder = "Search code or name")
            val list = table.perBase.keys.sorted().filter { query.isBlank() || it.contains(query, true) || (table.names[it] ?: "").contains(query, true) }
            if (list.isEmpty()) EmptyState("No match", "Try a code like INR or a name like rupee.")
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list, key = { it }) { code ->
                    ListRow(code, subtitle = table.names[code], onClick = { if (picking == "from") from = code else to = code; picking = null })
                    HorizontalDivider(color = Portfolio.colors.border)
                }
            }
        }
    }
}

private fun money(v: BigDecimal): String = NumberFormats.decimal(v.setScale(4, RoundingMode.HALF_EVEN).toDouble(), if (v.abs() < BigDecimal.ONE) 4 else 2)

@Composable
private fun CurrencyButton(label: String, code: String, name: String?, onClick: () -> Unit) {
    PortfolioCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Portfolio.colors.textSecondary)
        Text("$code · ${name ?: ""}", style = MaterialTheme.typography.titleMedium)
    }
}
