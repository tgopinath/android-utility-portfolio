package com.yourstudio.homeassistant.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AssignmentReturn
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.yourstudio.homeassistant.data.HomeDatabase
import com.yourstudio.homeassistant.data.ReceiptStore
import com.yourstudio.homeassistant.data.ReturnEntity
import com.yourstudio.homeassistant.data.WarrantyEntity
import com.yourstudio.homeassistant.domain.ReturnMath
import com.yourstudio.homeassistant.domain.ReturnStatus
import com.yourstudio.homeassistant.domain.WarrantyMath
import com.yourstudio.homeassistant.domain.WarrantyState
import com.yourstudio.homeassistant.reminders.HomeReminderGate
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.BottomSheet
import com.yourstudio.shared.designsystem.component.ChipPicker
import com.yourstudio.shared.designsystem.component.ConfirmationDialog
import com.yourstudio.shared.designsystem.component.DateField
import com.yourstudio.shared.designsystem.component.DropdownPicker
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.InputField
import com.yourstudio.shared.designsystem.component.NumberInput
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.SwitchRow
import com.yourstudio.shared.designsystem.component.TertiaryButton
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

// ================================================================ Warranty Tracker

@HiltViewModel
class WarrantyViewModel @Inject constructor(private val db: HomeDatabase, private val gate: HomeReminderGate, val receipts: ReceiptStore) : ViewModel() {
    val warranties = db.dao().warranties().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Saves [w]; a receipt that was replaced or removed is deleted from private storage. */
    fun save(w: WarrantyEntity, previousReceipt: String?) = viewModelScope.launch {
        val id = db.dao().upsertWarranty(w).let { if (w.id != 0L) w.id else it }
        if (previousReceipt != null && previousReceipt != w.receiptFile) receipts.delete(previousReceipt)
        db.dao().warranty(id)?.let { gate.syncWarranty(it) }
    }
    fun delete(w: WarrantyEntity) = viewModelScope.launch { gate.cancelWarranty(w.id); db.dao().deleteWarranty(w.id); receipts.delete(w.receiptFile) }
}

private enum class WFilter(val label: String) { All("All"), Active("Active"), Soon("Expiring"), Expired("Expired") }

@Composable
internal fun WarrantyScreen(host: ToolHost, vm: WarrantyViewModel = hiltViewModel()) {
    val list by vm.warranties.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(WFilter.All) }
    var editing by remember { mutableStateOf<WarrantyEntity?>(null) }
    val today = LocalDate.now()
    val rows = list.orEmpty().map { it to WarrantyMath.expiry(LocalDate.parse(it.purchaseDate), it.months) }.sortedBy { it.second }
    val shown = rows.filter { (_, exp) ->
        when (filter) {
            WFilter.All -> true
            WFilter.Active -> WarrantyMath.state(exp, today) == WarrantyState.Active
            WFilter.Soon -> WarrantyMath.state(exp, today) == WarrantyState.ExpiringSoon
            WFilter.Expired -> WarrantyMath.state(exp, today) == WarrantyState.Expired
        }
    }
    WithFab("Add warranty", { editing = WarrantyEntity(product = "", purchaseDate = today.toString(), months = 12, createdAt = System.currentTimeMillis()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list != null && rows.isEmpty()) {
                item { EmptyState("No warranties yet", "Add products with their purchase date and receipt. You'll be reminded before the warranty ends.", icon = Icons.Outlined.VerifiedUser) }
                return@LazyColumn
            }
            item { SegmentedPicker(WFilter.entries, filter, { it.label }, { filter = it }) }
            if (rows.any { it.first.remind }) item { NotificationsOffCard("warranty reminders") }
            if (shown.isEmpty()) item { Text("Nothing here.", style = MaterialTheme.typography.bodyMedium, color = com.yourstudio.shared.designsystem.theme.Portfolio.colors.textSecondary) }
            items(shown, key = { it.first.id }) { (w, exp) ->
                val state = WarrantyMath.state(exp, today)
                ItemCard({ editing = w }, highlight = state == WarrantyState.ExpiringSoon) {
                    TitleBlock(listOf(w.brand, w.product).filter { it.isNotBlank() }.joinToString(" "),
                        "${WarrantyMath.durationLabel(w.months)} · until ${exp.format(MediumDate)}" + (if (w.receiptFile != null) " · 📎 receipt" else "") +
                            "\n" + WarrantyMath.daysLeftLabel(exp, today),
                        subtitleColor = toneColor(when (state) { WarrantyState.Expired -> BannerTone.Error; WarrantyState.ExpiringSoon -> BannerTone.Warning; WarrantyState.Active -> BannerTone.Success }))
                }
            }
        }
    }
    editing?.let { w -> WarrantyEditor(w, vm, host, { editing = null }) }
}

@Composable
private fun WarrantyEditor(w: WarrantyEntity, vm: WarrantyViewModel, host: ToolHost, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var product by remember { mutableStateOf(w.product) }
    var brand by remember { mutableStateOf(w.brand) }
    var purchase by remember { mutableStateOf(LocalDate.parse(w.purchaseDate)) }
    var years by remember { mutableStateOf(w.months % 12 == 0) }
    var amount by remember { mutableStateOf(if (w.months % 12 == 0) (w.months / 12).toString() else w.months.toString()) }
    var receipt by remember { mutableStateOf(w.receiptFile) }
    var receiptMime by remember { mutableStateOf(w.receiptMime) }
    var remind by remember { mutableStateOf(w.remind) }
    var daysBefore by remember { mutableIntStateOf(w.daysBefore) }
    var notes by remember { mutableStateOf(w.notes) }
    var confirmDelete by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    // Receipts added in this sheet but not saved are cleaned up on cancel.
    val added = remember { mutableListOf<String>() }
    val askPermission = rememberReminderPermission("Home & Daily reminds you before a warranty runs out.")

    fun attach(uri: Uri?) {
        if (uri == null) return
        importing = true
        scope.launch {
            runCatching { vm.receipts.importFrom(uri) }
                .onSuccess { (name, mime) -> added += name; receipt = name; receiptMime = mime }
                .onFailure { host.toast("Couldn't read that file") }
            vm.receipts.clearCamera(); importing = false
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { attach(it) }
    var cameraTarget by remember { mutableStateOf<Pair<File, Uri>?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) attach(cameraTarget?.second) else vm.receipts.clearCamera() }

    val n = amount.toIntOrNull()
    val months = n?.let { if (years) it * 12 else it }
    val validMonths = months != null && months in 1..600
    val expiry = if (validMonths) WarrantyMath.expiry(purchase, months) else null
    val cancel = { added.filter { it != w.receiptFile }.forEach { vm.receipts.delete(it) }; onClose() }

    BottomSheet(cancel, if (w.id == 0L) "Add warranty" else "Edit warranty") {
        InputField(product, { product = it }, "Product")
        InputField(brand, { brand = it }, "Brand")
        DateField(purchase, { purchase = it }, "Purchase date", error = if (purchase.isAfter(LocalDate.now())) "In the future" else null)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(amount, { amount = it }, "Warranty", Modifier.weight(1f), allowDecimal = false, error = if (n != null && !validMonths) "Up to 50 years" else null)
            SegmentedPicker(listOf(false, true), years, { if (it) "Years" else "Months" }, { y ->
                // keep the same length when switching units, where it divides evenly
                if (y != years && n != null) amount = if (y) (if (n % 12 == 0) (n / 12).toString() else amount) else (n * 12).toString()
                years = y
            }, Modifier.weight(1.2f).padding(top = 8.dp))
        }
        expiry?.let { InfoBanner("Expires ${it.format(MediumDate)} (${WarrantyMath.daysLeftLabel(it, LocalDate.now()).lowercase()}). Some warranties start from delivery or installation — check the card.") }

        Text("Receipt", style = MaterialTheme.typography.labelLarge)
        if (receipt != null) {
            Text(if (receiptMime == "application/pdf") "PDF attached" else "Photo attached", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TertiaryButton("Open", { runCatching { context.startActivity(vm.receipts.viewIntent(receipt!!, receiptMime ?: "*/*")) }.onFailure { host.toast("No app can open this file") } })
                TertiaryButton("Share", { context.startActivity(vm.receipts.shareIntent(receipt!!, receiptMime ?: "*/*", "Receipt")) })
                TertiaryButton("Remove", { receipt = null; receiptMime = null })
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(if (importing) "Adding…" else "Photo or PDF", { pick.launch(arrayOf("image/*", "application/pdf")) }, Modifier.weight(1f), enabled = !importing)
            SecondaryButton("Take photo", {
                cameraTarget = vm.receipts.newCameraTarget()
                runCatching { camera.launch(cameraTarget!!.second) }.onFailure { host.toast("No camera app found") }
            }, Modifier.weight(1f), enabled = !importing)
        }
        Text("Kept privately in the app. It leaves your phone only if you share it.", style = MaterialTheme.typography.bodySmall, color = com.yourstudio.shared.designsystem.theme.Portfolio.colors.textSecondary)

        SwitchRow("Remind me before it ends", remind, { remind = it; askPermission(it) })
        if (remind) ChipPicker(listOf(7, 30, 60, 90), daysBefore, { "$it days before" }, { daysBefore = it })
        InputField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2, supporting = "Serial number, service centre, claim steps")
        PrimaryButton("Save", {
            vm.save(w.copy(product = product.trim(), brand = brand.trim(), purchaseDate = purchase.toString(), months = months!!, receiptFile = receipt, receiptMime = receiptMime,
                remind = remind, daysBefore = daysBefore, notes = notes.trim()), w.receiptFile)
            added.filter { it != receipt }.forEach { vm.receipts.delete(it) }
            onClose()
        }, enabled = product.isNotBlank() && validMonths && !purchase.isAfter(LocalDate.now()) && !importing)
        if (w.id != 0L) SecondaryButton("Delete warranty", { confirmDelete = true }, Modifier.fillMaxWidth())
    }
    if (confirmDelete) ConfirmationDialog("Delete ${w.product}?", "The warranty and its receipt are deleted from this app.", "Delete", {
        added.forEach { vm.receipts.delete(it) }; vm.delete(w); onClose()
    }, { confirmDelete = false }, destructive = true)
}

// ================================================================ Return Date Reminder

@HiltViewModel
class ReturnsViewModel @Inject constructor(private val db: HomeDatabase, private val gate: HomeReminderGate) : ViewModel() {
    val returns = db.dao().returns().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    fun save(r: ReturnEntity) = viewModelScope.launch {
        val id = db.dao().upsertReturn(r).let { if (r.id != 0L) r.id else it }
        db.dao().returnItem(id)?.let { gate.syncReturn(it) }
    }
    fun delete(r: ReturnEntity) = viewModelScope.launch { gate.cancelReturn(r.id); db.dao().deleteReturn(r.id) }
}

internal fun returnStatus(r: ReturnEntity) = runCatching { ReturnStatus.valueOf(r.status) }.getOrDefault(ReturnStatus.Pending)

@Composable
internal fun ReturnsScreen(host: ToolHost, vm: ReturnsViewModel = hiltViewModel()) {
    val list by vm.returns.collectAsStateWithLifecycle()
    var openOnly by rememberSaveable { mutableStateOf(true) }
    var editing by remember { mutableStateOf<ReturnEntity?>(null) }
    val today = LocalDate.now()
    val all = list.orEmpty()
    val shown = all.filter { !openOnly || returnStatus(it) == ReturnStatus.Pending || returnStatus(it) == ReturnStatus.Started }
    WithFab("Add purchase", { editing = ReturnEntity(product = "", purchaseDate = today.toString(), deadline = ReturnMath.deadline(today, 7).toString(), createdAt = System.currentTimeMillis()) }) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (list != null && all.isEmpty()) {
                item { EmptyState("No purchases tracked", "Add something you might send back, with its return deadline. You'll get a reminder before the window closes.", icon = Icons.AutoMirrored.Outlined.AssignmentReturn) }
                return@LazyColumn
            }
            item { SegmentedPicker(listOf(true, false), openOnly, { if (it) "Open" else "All" }, { openOnly = it }) }
            if (all.any { it.remind && returnStatus(it) == ReturnStatus.Pending }) item { NotificationsOffCard("return reminders") }
            if (shown.isEmpty()) item { Text("No open returns.", style = MaterialTheme.typography.bodyMedium, color = com.yourstudio.shared.designsystem.theme.Portfolio.colors.textSecondary) }
            items(shown, key = { it.id }) { r ->
                val deadline = LocalDate.parse(r.deadline)
                val status = returnStatus(r)
                val left = ReturnMath.daysLeft(deadline, today)
                ItemCard({ editing = r }, highlight = status == ReturnStatus.Pending && left in 0..2) {
                    TitleBlock(r.product,
                        listOf(r.store, r.orderNumber.takeIf { it.isNotBlank() }?.let { "#$it" }.orEmpty(), "by ${deadline.format(MediumDate)}").filter { it.isNotBlank() }.joinToString(" · ") +
                            "\n" + ReturnMath.label(deadline, today, status),
                        subtitleColor = toneColor(when {
                            status != ReturnStatus.Pending -> if (status == ReturnStatus.Started) BannerTone.Info else BannerTone.Success
                            left < 0 -> BannerTone.Error; left <= 2 -> BannerTone.Warning; else -> BannerTone.Info
                        }))
                }
            }
        }
    }
    editing?.let { r -> ReturnEditor(r, { vm.save(it); editing = null }, { vm.delete(it); editing = null }, { editing = null }) }
}

@Composable
private fun ReturnEditor(r: ReturnEntity, onSave: (ReturnEntity) -> Unit, onDelete: (ReturnEntity) -> Unit, onDismiss: () -> Unit) {
    var product by remember { mutableStateOf(r.product) }
    var store by remember { mutableStateOf(r.store) }
    var purchase by remember { mutableStateOf(LocalDate.parse(r.purchaseDate)) }
    var deadline by remember { mutableStateOf(LocalDate.parse(r.deadline)) }
    var order by remember { mutableStateOf(r.orderNumber) }
    var status by remember { mutableStateOf(returnStatus(r)) }
    var remind by remember { mutableStateOf(r.remind) }
    var daysBefore by remember { mutableIntStateOf(r.daysBefore) }
    var notes by remember { mutableStateOf(r.notes) }
    var confirmDelete by remember { mutableStateOf(false) }
    val askPermission = rememberReminderPermission("Home & Daily reminds you before a return window closes.")
    val window = ChronoUnit.DAYS.between(purchase, deadline)
    BottomSheet(onDismiss, if (r.id == 0L) "Add purchase" else "Edit purchase") {
        InputField(product, { product = it }, "Product")
        InputField(store, { store = it }, "Store")
        DateField(purchase, { val w = ChronoUnit.DAYS.between(purchase, deadline); purchase = it; if (w >= 0) deadline = it.plusDays(w) }, "Purchase or delivery date")
        ChipPicker(listOf(7L, 10L, 14L, 30L), window, { "$it days" }, { deadline = purchase.plusDays(it) })
        DateField(deadline, { deadline = it }, "Last day to return", error = if (deadline.isBefore(purchase)) "Before the purchase date" else null,
            supporting = "Check the store's policy — some count from delivery")
        InputField(order, { order = it }, "Order number")
        DropdownPicker(ReturnStatus.entries, status, "Status", { it.label }, { status = it })
        SwitchRow("Remind me", remind, { remind = it; askPermission(it) }, supporting = "Daily from the day you choose until the deadline, while not returned")
        if (remind) ChipPicker(listOf(1, 2, 3, 7), daysBefore, { "$it day${if (it == 1) "" else "s"} before" }, { daysBefore = it })
        InputField(notes, { notes = it }, "Notes", singleLine = false, minLines = 2, supporting = "Reason, pickup slot, refund method")
        PrimaryButton("Save", {
            onSave(r.copy(product = product.trim(), store = store.trim(), purchaseDate = purchase.toString(), deadline = deadline.toString(), orderNumber = order.trim(),
                status = status.name, remind = remind, daysBefore = daysBefore, notes = notes.trim()))
        }, enabled = product.isNotBlank() && !deadline.isBefore(purchase))
        if (r.id != 0L) SecondaryButton("Delete", { confirmDelete = true }, Modifier.fillMaxWidth())
    }
    if (confirmDelete) ConfirmationDialog("Delete ${r.product}?", "It's removed from your list.", "Delete", { onDelete(r) }, { confirmDelete = false }, destructive = true)
}
