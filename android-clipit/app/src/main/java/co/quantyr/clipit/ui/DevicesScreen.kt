package co.quantyr.clipit.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import co.quantyr.clipit.R
import co.quantyr.clipit.core.ConnStatus
import co.quantyr.clipit.core.HistoryItem
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.core.UiConn
import co.quantyr.clipit.core.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One device: a paired one, or an unknown one on the network. */
private data class DeviceRow(
    val id: String,
    val name: String,
    val platform: String,
    val conn: UiConn?,
    val online: Boolean,
    val paused: Boolean,
)

private enum class PairedStatus(val label: String) {
    CONNECTED("Connected"), CONNECTING("Connecting…"), DISCONNECTED("Disconnected"), OFFLINE("Not on this Wi-Fi")
}

private fun DeviceRow.pairedStatus() = when {
    conn?.status == ConnStatus.READY -> PairedStatus.CONNECTED
    paused -> PairedStatus.DISCONNECTED
    conn != null || online -> PairedStatus.CONNECTING
    else -> PairedStatus.OFFLINE
}

private fun pairedRows(s: UiState) = s.trusted.map { t ->
    DeviceRow(
        t.id, t.name, t.platform,
        conn = s.connections.firstOrNull { it.peerId == t.id },
        online = s.discovered.any { it.id == t.id },
        paused = t.id in s.paused,
    )
}

/** Devices on the network that aren't paired, plus any that dialed us to pair. */
private fun unknownRows(s: UiState): List<DeviceRow> {
    val known = s.trusted.map { it.id }.toSet()
    val rows = LinkedHashMap<String, DeviceRow>()
    s.discovered.filter { it.id !in known }.forEach { d ->
        rows[d.id] = DeviceRow(d.id, d.name, d.platform, s.connections.firstOrNull { it.peerId == d.id }, true, false)
    }
    s.connections.filter { it.peerId != null && it.peerId !in known && it.peerId !in rows }.forEach { c ->
        rows[c.peerId!!] = DeviceRow(c.peerId, c.name ?: c.addr, c.platform ?: "", c, false, false)
    }
    return rows.values.toList()
}

private fun platformLabel(platform: String) = when (platform.lowercase()) {
    "ios" -> "iPhone or iPad"
    "android" -> "Android"
    "macos", "mac" -> "Mac"
    "windows" -> "Windows"
    "linux" -> "Linux"
    else -> platform.ifBlank { "Unknown device type" }
}

private fun platformIcon(platform: String) = when (platform.lowercase()) {
    "ios", "android" -> R.drawable.md_smartphone
    "macos", "mac" -> R.drawable.md_laptop
    else -> R.drawable.md_desktop
}

@Composable
fun DevicesScreen(s: UiState, sideLog: Boolean, banner: (@Composable () -> Unit)?, openLog: () -> Unit, modifier: Modifier) {
    if (!sideLog) {
        LazyColumn(modifier, contentPadding = PagePadding) { devices(s, banner, openLog) }
        return
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PagePadding) { devices(s, banner, openLog = null) }
        Column(Modifier.weight(0.85f).fillMaxHeight().padding(start = 8.dp, end = 16.dp, bottom = 24.dp)) {
            SectionHeader("Connection log")
            LogPanel(s.events, Modifier.weight(1f, fill = false))
        }
    }
}

private val PagePadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)

/** [openLog] is null when the log already shows beside the list. */
private fun LazyListScope.devices(s: UiState, banner: (@Composable () -> Unit)?, openLog: (() -> Unit)?) {
    val paired = pairedRows(s)
    val (asking, nearby) = unknownRows(s).partition { it.conn?.status == ConnStatus.NEEDS_APPROVAL && it.conn.code != null }

    if (banner != null) item(key = "banner") { banner() }
    if (asking.isNotEmpty()) {
        item(key = "h-asking") { SectionHeader("Wants to pair", Modifier.animateItem()) }
        items(asking, key = { "a-" + it.id }) { PairingCard(it, Modifier.animateItem().padding(bottom = 8.dp)) }
    }

    item(key = "h-paired") { SectionHeader("Paired devices") }
    if (paired.isEmpty()) item(key = "no-paired") { SupportingText("Devices you pair with show up here and reconnect on their own.") }
    itemsIndexed(paired, key = { _, d -> "k-" + d.id }) { i, d ->
        PairedDeviceRow(d, groupShape(i, paired.size), Modifier.animateItem().padding(bottom = if (i < paired.lastIndex) GroupGap else 0.dp))
    }

    item(key = "h-nearby") { SectionHeader("Nearby") }
    itemsIndexed(nearby, key = { _, d -> "u-" + d.id }) { i, d ->
        NearbyDeviceRow(d, groupShape(i, nearby.size), Modifier.animateItem().padding(bottom = if (i < nearby.lastIndex) GroupGap else 0.dp))
    }
    item(key = "searching") {
        SupportingText(
            "Looking for devices on this Wi-Fi. Open Clipward on another device to pair it. This one shows up as ${s.myName}.",
            Modifier.padding(top = if (nearby.isEmpty()) 0.dp else 8.dp),
        )
    }

    if (openLog != null) item(key = "log") {
        Spacer(Modifier.height(24.dp))
        LinkRow(
            "Connection log", groupShape(0, 1), openLog,
            supporting = "Last 24 hours",
            leading = { DeviceBadge(R.drawable.md_terminal) },
        )
    }
}

@Composable
private fun DeviceBadge(icon: Int) =
    IconBadge(icon, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)

@Composable
private fun PairedDeviceRow(d: DeviceRow, shape: Shape, modifier: Modifier) {
    var menu by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    val status = d.pairedStatus()
    GroupRow(
        d.name, shape, modifier,
        supporting = status.label,
        statusColor = when (status) {
            PairedStatus.CONNECTED -> successColor
            PairedStatus.CONNECTING -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.outline
        },
        leading = { DeviceBadge(platformIcon(d.platform)) },
        action = if (status == PairedStatus.DISCONNECTED) {
            { FilledTonalButton(onClick = { SyncEngine.connect(d.id) }) { Text("Connect") } }
        } else null,
        trailing = {
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.md_more_vert), "Options for ${d.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (status == PairedStatus.CONNECTED || status == PairedStatus.CONNECTING) DropdownMenuItem(
                        text = { Text("Disconnect") },
                        onClick = { menu = false; SyncEngine.disconnect(d.id) },
                    )
                    DropdownMenuItem(
                        text = { Text("Forget device") },
                        onClick = { menu = false; confirmForget = true },
                        colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error),
                    )
                }
            }
        },
    )
    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        title = { Text("Forget ${d.name}?") },
        text = { Text("To sync with it again, you'll need to pair it and compare codes.") },
        confirmButton = {
            TextButton(
                onClick = { confirmForget = false; SyncEngine.forget(d.id) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Forget") }
        },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } },
    )
}

@Composable
private fun NearbyDeviceRow(d: DeviceRow, shape: Shape, modifier: Modifier) = GroupRow(
    d.name, shape, modifier,
    supporting = d.conn?.status?.label ?: platformLabel(d.platform),
    leading = { DeviceBadge(platformIcon(d.platform)) },
    action = if (d.conn == null) {
        { FilledTonalButton(onClick = { SyncEngine.pair(d.id) }, modifier = Modifier.padding(end = 8.dp)) { Text("Pair") } }
    } else null,
)

/** A device asking to pair: the one thing on this screen that needs an answer. */
@Composable
private fun PairingCard(d: DeviceRow, modifier: Modifier) {
    val conn = d.conn ?: return
    val code = conn.code ?: return
    Card(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(platformIcon(d.platform), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                    Text("Check that it shows the same code", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text(
                code.chunked(3).joinToString(" "),
                style = MaterialTheme.typography.displaySmall.copy(fontFamily = FontFamily.Monospace),
                textAlign = TextAlign.Center,
                // Digit by digit: TalkBack would otherwise read two large numbers.
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                    .semantics { contentDescription = "Code " + code.toList().joinToString(" ") },
            )
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = { SyncEngine.rejectPair(conn.key) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
                ) { Text("Reject") }
                Button(onClick = { SyncEngine.acceptPair(conn.key) }) { Text("Codes match") }
            }
        }
    }
}

// ---------------- connection log ----------------

@Composable
fun LogPage(events: List<HistoryItem>, modifier: Modifier) =
    Box(modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) { LogPanel(events, Modifier) }

/** The last day's connection events, newest first. Long lines scroll sideways together. */
@Composable
private fun LogPanel(events: List<HistoryItem>, modifier: Modifier) {
    if (events.isEmpty()) {
        SupportingText("Nothing yet. Connections from the last 24 hours show up here.")
        return
    }
    BoxWithConstraints(modifier.fillMaxWidth().background(groupColor, MaterialTheme.shapes.large)) {
        val minWidth = maxWidth
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.widthIn(min = minWidth), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(events) { LogLine(it) }
            }
        }
    }
}

@Composable
private fun LogLine(e: HistoryItem) {
    val colors = MaterialTheme.colorScheme
    val color = when {
        e.text.startsWith("Disconnected") || e.text.startsWith("Forgotten") -> colors.error
        e.text.contains("onnected") -> successColor
        e.text.startsWith("Pairing") -> colors.tertiary
        else -> colors.onSurface
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = colors.onSurfaceVariant)) { append(logTime(e.ts)); append("  ") }
            withStyle(SpanStyle(color = colors.primary)) { append(e.device); append("  ") }
            withStyle(SpanStyle(color = color)) { append(e.text) }
        },
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        maxLines = 1,
        softWrap = false,
    )
}

private fun logTime(ts: Long): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ts))
