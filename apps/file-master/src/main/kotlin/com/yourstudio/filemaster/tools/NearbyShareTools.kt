package com.yourstudio.filemaster.tools

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.yourstudio.filemaster.data.OutputStore
import com.yourstudio.filemaster.domain.Sizes
import com.yourstudio.filemaster.domain.TransferManifest
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.designsystem.component.BannerTone
import com.yourstudio.shared.designsystem.component.EmptyState
import com.yourstudio.shared.designsystem.component.InfoBanner
import com.yourstudio.shared.designsystem.component.PortfolioCard
import com.yourstudio.shared.designsystem.component.PrimaryButton
import com.yourstudio.shared.designsystem.component.SecondaryButton
import com.yourstudio.shared.designsystem.component.SectionTitle
import com.yourstudio.shared.designsystem.component.SegmentedPicker
import com.yourstudio.shared.designsystem.component.TertiaryButton
import com.yourstudio.shared.designsystem.component.ToolBody
import com.yourstudio.shared.designsystem.theme.Portfolio
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

// ================================================================ Share Files Nearby (offline, phone to phone)
//
// Google Play services Nearby Connections, P2P_POINT_TO_POINT: phones find each other over
// Bluetooth and BLE, then move the files over a direct Wi-Fi link. No internet, no account, and no
// server: files go straight from one phone to the other. Both phones need File Master open on this
// screen; one taps Receive, the other Send.

private const val SERVICE_ID = "com.yourstudio.filemaster.share"

data class NearbyPhone(val endpointId: String, val name: String)
data class PendingConnection(val endpointId: String, val name: String, val code: String, val incoming: Boolean)
data class TransferRow(val payloadId: Long, val name: String, val total: Long, val done: Long, val state: State) {
    enum class State { WAITING, MOVING, DONE, FAILED }
}

enum class ShareRole { IDLE, SENDING, RECEIVING }

@HiltViewModel
class NearbyShareViewModel @Inject constructor(@ApplicationContext private val context: Context, val output: OutputStore) : ViewModel() {
    private val client by lazy { Nearby.getConnectionsClient(context) }
    private val options = Strategy.P2P_POINT_TO_POINT

    val role = MutableStateFlow(ShareRole.IDLE)
    val phones = MutableStateFlow<List<NearbyPhone>>(emptyList())
    val pending = MutableStateFlow<PendingConnection?>(null)
    val connectedTo = MutableStateFlow<NearbyPhone?>(null)
    val transfers = MutableStateFlow<List<TransferRow>>(emptyList())
    val received = MutableStateFlow<List<File>>(emptyList())
    val message = MutableStateFlow<String?>(null)

    /** Files to send, set before connecting. */
    var outgoing: List<Uri> = emptyList()

    private val myName = (Build.MODEL ?: "Android phone").take(40)

    // Receiving side bookkeeping.
    private var manifest: TransferManifest? = null
    private val incomingFiles = HashMap<Long, Payload>()
    private val finishedUnnamed = HashSet<Long>()
    // Sending side: file descriptors stay open until the transfer finishes.
    private val openFds = HashMap<Long, ParcelFileDescriptor>()

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> {
                    val m = payload.asBytes()?.let(TransferManifest::decode) ?: return
                    manifest = m
                    transfers.value = m.files.map { TransferRow(it.payloadId, it.name, it.size, 0, TransferRow.State.WAITING) }
                    finishedUnnamed.toList().forEach { id -> finishedUnnamed.remove(id); saveIncoming(id) }
                }
                Payload.Type.FILE -> incomingFiles[payload.id] = payload
                else -> Unit
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            val state = when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> TransferRow.State.DONE
                PayloadTransferUpdate.Status.IN_PROGRESS -> TransferRow.State.MOVING
                else -> TransferRow.State.FAILED
            }
            transfers.value = transfers.value.map { if (it.payloadId == update.payloadId) it.copy(done = update.bytesTransferred, total = update.totalBytes.takeIf { t -> t > 0 } ?: it.total, state = state) else it }
            if (state == TransferRow.State.DONE || state == TransferRow.State.FAILED) {
                openFds.remove(update.payloadId)?.close()
                if (state == TransferRow.State.DONE && update.payloadId in incomingFiles) {
                    if (manifest?.files?.any { it.payloadId == update.payloadId } == true) saveIncoming(update.payloadId) else finishedUnnamed += update.payloadId
                }
                checkFinished()
            }
        }
    }

    /** Moves a finished incoming file out of Nearby's download area into the app's output folder, under its real name. */
    private fun saveIncoming(payloadId: Long) {
        val payload = incomingFiles.remove(payloadId) ?: return
        val entry = manifest?.files?.firstOrNull { it.payloadId == payloadId }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val target = output.newFile(entry?.name ?: "file-$payloadId")
                val f = payload.asFile() ?: error("No file in payload")
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) f.asUri() else null
                if (uri != null) {
                    context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
                    runCatching { context.contentResolver.delete(uri, null, null) }
                } else {
                    @Suppress("DEPRECATION") val jf = f.asJavaFile() ?: error("No file in payload")
                    if (!jf.renameTo(target)) { jf.copyTo(target, overwrite = true); jf.delete() }
                }
                target
            }.onSuccess { received.value = received.value + it }
                .onFailure { message.value = "Couldn't save ${entry?.name ?: "a file"}: ${it.message}" }
        }
    }

    private fun checkFinished() {
        val rows = transfers.value
        if (rows.isEmpty() || rows.any { it.state == TransferRow.State.WAITING || it.state == TransferRow.State.MOVING }) return
        val failed = rows.count { it.state == TransferRow.State.FAILED }
        message.value = when {
            role.value == ShareRole.SENDING && failed == 0 -> "Sent ${rows.size} file${if (rows.size == 1) "" else "s"}."
            role.value == ShareRole.SENDING -> "$failed of ${rows.size} files didn't arrive. Keep the phones close and try again."
            failed == 0 -> "Received ${rows.size} file${if (rows.size == 1) "" else "s"}. Save or share them below."
            else -> "$failed of ${rows.size} files didn't arrive."
        }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            // Both phones show the same short code; the user checks they match before accepting.
            pending.value = PendingConnection(endpointId, info.endpointName, info.authenticationDigits, info.isIncomingConnection)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (!result.status.isSuccess) { message.value = "The other phone didn't accept."; connectedTo.value = null; return }
            val name = acceptedNames[endpointId] ?: phones.value.firstOrNull { it.endpointId == endpointId }?.name ?: "phone"
            pending.value = null
            connectedTo.value = NearbyPhone(endpointId, name)
            client.stopDiscovery(); client.stopAdvertising()
            if (role.value == ShareRole.SENDING) send(endpointId)
            else message.value = "Connected to $name. Waiting for files…"
        }

        override fun onDisconnected(endpointId: String) {
            if (connectedTo.value?.endpointId == endpointId) connectedTo.value = null
            transfers.value = transfers.value.map { if (it.state == TransferRow.State.DONE) it else it.copy(state = TransferRow.State.FAILED) }
            openFds.values.forEach { runCatching { it.close() } }; openFds.clear()
            checkFinished()
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId == SERVICE_ID && phones.value.none { it.endpointId == endpointId }) phones.value = phones.value + NearbyPhone(endpointId, info.endpointName)
        }
        override fun onEndpointLost(endpointId: String) { phones.value = phones.value.filterNot { it.endpointId == endpointId } }
    }

    fun startReceiving() {
        reset(); role.value = ShareRole.RECEIVING
        client.startAdvertising(myName, SERVICE_ID, lifecycle, AdvertisingOptions.Builder().setStrategy(options).build())
            .addOnSuccessListener { message.value = "Visible as “$myName”. On the other phone, open Share Files Nearby and tap Send." }
            .addOnFailureListener { fail(it) }
    }

    fun startSending(files: List<Uri>) {
        reset(); outgoing = files; role.value = ShareRole.SENDING
        client.startDiscovery(SERVICE_ID, discovery, DiscoveryOptions.Builder().setStrategy(options).build())
            .addOnSuccessListener { message.value = "Looking for phones… On the other phone, open Share Files Nearby and tap Receive." }
            .addOnFailureListener { fail(it) }
    }

    fun connect(phone: NearbyPhone) {
        client.requestConnection(myName, phone.endpointId, lifecycle).addOnFailureListener { fail(it) }
    }

    private val acceptedNames = HashMap<String, String>()
    fun accept(p: PendingConnection) {
        acceptedNames[p.endpointId] = p.name; pending.value = null
        message.value = "Waiting for ${p.name} to confirm…"
        client.acceptConnection(p.endpointId, payloads).addOnFailureListener { fail(it) }
    }
    fun reject(p: PendingConnection) { client.rejectConnection(p.endpointId); pending.value = null }

    private fun send(endpointId: String) {
        val resolver = context.contentResolver
        val prepared = outgoing.mapNotNull { uri ->
            runCatching {
                val d = output.describe(uri)
                val fd = resolver.openFileDescriptor(uri, "r") ?: return@runCatching null
                val p = Payload.fromFile(fd)
                openFds[p.id] = fd
                Triple(p, d, fd)
            }.getOrNull()
        }
        if (prepared.isEmpty()) { message.value = "Couldn't open the files. Pick them again."; return }
        val m = TransferManifest(prepared.map { (p, d, fd) -> TransferManifest.Entry(p.id, d.name, if (d.size >= 0) d.size else fd.statSize, d.mime) })
        transfers.value = m.files.map { TransferRow(it.payloadId, it.name, it.size, 0, TransferRow.State.WAITING) }
        client.sendPayload(endpointId, Payload.fromBytes(m.encode()))
        prepared.forEach { (p, _, _) -> client.sendPayload(endpointId, p) }
        message.value = "Sending to ${connectedTo.value?.name ?: "the other phone"}…"
    }

    private fun fail(e: Exception) {
        val code = (e as? com.google.android.gms.common.api.ApiException)?.statusCode
        message.value = when (code) {
            com.google.android.gms.nearby.connection.ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING,
            com.google.android.gms.nearby.connection.ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING -> return
            com.google.android.gms.nearby.connection.ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_COARSE_LOCATION,
            com.google.android.gms.nearby.connection.ConnectionsStatusCodes.MISSING_PERMISSION_ACCESS_FINE_LOCATION,
            com.google.android.gms.nearby.connection.ConnectionsStatusCodes.MISSING_PERMISSION_BLUETOOTH,
            com.google.android.gms.nearby.connection.ConnectionsStatusCodes.MISSING_PERMISSION_NEARBY_WIFI_DEVICES -> "Allow Nearby devices access, then try again."
            else -> "Couldn't connect: ${e.message ?: "turn on Bluetooth and Wi-Fi and try again"}"
        }
    }

    fun stop() { reset(); role.value = ShareRole.IDLE; message.value = null }

    private fun reset() {
        runCatching { client.stopAllEndpoints(); client.stopAdvertising(); client.stopDiscovery() }
        openFds.values.forEach { runCatching { it.close() } }; openFds.clear()
        phones.value = emptyList(); pending.value = null; connectedTo.value = null; transfers.value = emptyList()
        manifest = null; incomingFiles.clear(); finishedUnnamed.clear()
    }

    override fun onCleared() { reset() }

    companion object {
        /** Runtime permissions Nearby Connections needs on this Android version. */
        fun permissions(sdk: Int = Build.VERSION.SDK_INT): List<String> = buildList {
            if (sdk >= 31) { add(Manifest.permission.BLUETOOTH_SCAN); add(Manifest.permission.BLUETOOTH_ADVERTISE); add(Manifest.permission.BLUETOOTH_CONNECT) }
            if (sdk >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
            if (sdk <= 32) add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
}

@Composable
internal fun ShareFilesScreen(host: ToolHost, vm: NearbyShareViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val role by vm.role.collectAsStateWithLifecycle()
    val phones by vm.phones.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val connected by vm.connectedTo.collectAsStateWithLifecycle()
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val received by vm.received.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var mode by rememberSaveable { mutableStateOf("send") }
    val files = remember { mutableStateListOf<Uri>() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked -> picked.forEach { if (it !in files) files.add(it) } }
    var afterGrant by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) afterGrant?.invoke() else vm.message.value = "Nearby devices access is needed to find the other phone."
        afterGrant = null
    }
    fun withPermissions(block: () -> Unit) {
        val missing = NearbyShareViewModel.permissions().filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) block() else { afterGrant = block; ask.launch(missing.toTypedArray()) }
    }
    ToolBody("Send files straight to a phone nearby, with no internet or mobile data. Open this screen on both phones: one taps Receive, the other Send.") {
        if (role == ShareRole.IDLE) SegmentedPicker(listOf("send", "receive"), mode, { if (it == "send") "Send" else "Receive" }, { mode = it })

        if (role == ShareRole.IDLE && mode == "send") {
            SecondaryButton(if (files.isEmpty()) "Choose files" else "Add more files", { pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth())
            if (files.isEmpty()) EmptyState("No files chosen", "Pick photos, videos, PDFs or anything else.", icon = Icons.AutoMirrored.Outlined.InsertDriveFile)
            val described = files.map { vm.output.describe(it) }
            described.forEach { f ->
                ItemCard(null) {
                    Icon(iconFor(f.mime, false), null, Modifier.size(20.dp), tint = Portfolio.colors.textSecondary)
                    TitleBlock(f.name, if (f.size >= 0) Sizes.format(f.size) else null)
                    TertiaryButton("Remove", { files.remove(f.uri) })
                }
            }
            if (files.isNotEmpty()) {
                Text("${files.size} file${if (files.size == 1) "" else "s"} · ${Sizes.format(described.sumOf { it.size.coerceAtLeast(0) })}", style = MaterialTheme.typography.titleSmall)
                PrimaryButton("Find a phone to send to", { withPermissions { vm.startSending(files.toList()) } }, Modifier.fillMaxWidth())
                TertiaryButton("Other ways to send (Quick Share, Bluetooth)", { context.startSafely(shareFilesIntent(files.toList(), described.map { it.mime }), host) })
            }
        }
        if (role == ShareRole.IDLE && mode == "receive") {
            PrimaryButton("Receive files", { withPermissions { vm.startReceiving() } }, Modifier.fillMaxWidth())
        }

        message?.let { InfoBanner(it, tone = BannerTone.Info) }

        if (role == ShareRole.SENDING && connected == null) {
            SectionTitle("Phones nearby")
            if (phones.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Portfolio.colors.primary)
            phones.forEach { p ->
                ItemCard({ vm.connect(p) }) {
                    Icon(Icons.Outlined.PhoneAndroid, null, Modifier.size(20.dp), tint = Portfolio.colors.textSecondary)
                    TitleBlock(p.name, "Tap to send")
                }
            }
        }

        if (transfers.isNotEmpty()) {
            SectionTitle(if (role == ShareRole.SENDING) "Sending" else "Receiving")
            transfers.forEach { t ->
                PortfolioCard(Modifier.fillMaxWidth()) {
                    Text(t.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    val frac = if (t.total > 0) (t.done.toFloat() / t.total).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(progress = { if (t.state == TransferRow.State.DONE) 1f else frac }, modifier = Modifier.fillMaxWidth(), color = Portfolio.colors.primary)
                    Text(when (t.state) {
                        TransferRow.State.WAITING -> "Waiting"
                        TransferRow.State.MOVING -> "${Sizes.format(t.done)} of ${Sizes.format(t.total)}"
                        TransferRow.State.DONE -> "Done · ${Sizes.format(t.total)}"
                        TransferRow.State.FAILED -> "Didn't arrive"
                    }, style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary)
                }
            }
        }

        if (received.isNotEmpty()) {
            SectionTitle("Received")
            received.forEach { Text("• ${it.name} · ${Sizes.format(it.length())}", style = MaterialTheme.typography.bodySmall, color = Portfolio.colors.textSecondary) }
            OutputActions(received, if (received.size == 1) mimeOf(received[0].name) else "*/*", vm.output, host)
        }

        if (role != ShareRole.IDLE) SecondaryButton(if (transfers.isNotEmpty() && transfers.none { it.state == TransferRow.State.MOVING || it.state == TransferRow.State.WAITING }) "Done" else "Stop", { vm.stop() }, Modifier.fillMaxWidth())

        InfoBanner("Uses Bluetooth to find the other phone and a direct Wi-Fi link to move the files, so it's fast and needs no internet. Files go only to the phone you pick, after you both confirm the same code.", tone = BannerTone.Info)
    }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.reject(p) },
            title = { Text(if (p.incoming) "Receive from ${p.name}?" else "Send to ${p.name}?") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Check both phones show", style = MaterialTheme.typography.bodyMedium)
                    Text(p.code, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace))
                }
            },
            confirmButton = { TextButton(onClick = { vm.accept(p) }) { Text("Codes match") } },
            dismissButton = { TextButton(onClick = { vm.reject(p) }) { Text("Cancel") } },
        )
    }
}

/** Mime type from a file name, for opening a received file. */
internal fun mimeOf(name: String): String =
    android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
