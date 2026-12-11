package co.quantyr.clipit.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.ClipData
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import co.quantyr.clipit.R
import co.quantyr.clipit.service.ClipKeyboardService
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.core.content.ContextCompat
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import co.quantyr.clipit.core.Retention
import co.quantyr.clipit.core.HistoryItem
import co.quantyr.clipit.core.UiConn
import co.quantyr.clipit.core.Analytics
import co.quantyr.clipit.core.ConnStatus
import co.quantyr.clipit.core.LocalNetwork
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.core.UiState
import co.quantyr.clipit.service.SyncService
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_DEVICES = 1
    }

    /** Set when opened from a "device disconnected" notification. */
    private var requestedTab by mutableStateOf<Int?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestedTab = intent.getIntExtra(EXTRA_TAB, -1).takeIf { it >= 0 }
    }

    /** Shown as a banner while the Android 17 local network permission is missing. */
    private var needsLocalNetwork by mutableStateOf(false)

    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            needsLocalNetwork = !LocalNetwork.isGranted(this)
            SyncService.start(this) // also starts the engine once the permission is granted
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        SyncEngine.init(this)
        requestedTab = intent.getIntExtra(EXTRA_TAB, -1).takeIf { it >= 0 }

        val missing = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
            if (!LocalNetwork.isGranted(this@MainActivity)) add(LocalNetwork.PERMISSION)
        }
        needsLocalNetwork = !LocalNetwork.isGranted(this)
        if (missing.isNotEmpty()) permissions.launch(missing.toTypedArray()) else SyncService.start(this)

        setContent {
            MaterialTheme(colorScheme = ClipItColors) {
                val state by SyncEngine.state.collectAsState()
                val blocked by LocalNetwork.blocked.collectAsState()
                Screen(
                    state,
                    needsLocalNetwork = needsLocalNetwork || (blocked && !LocalNetwork.isGranted(this@MainActivity)),
                    onAllowLocalNetwork = ::allowLocalNetwork,
                    onSend = ::sendText,
                    onPaste = ::readClipboard,
                    requestedTab = requestedTab,
                    onTabHandled = { requestedTab = null },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may have granted the permission in Settings while we were away.
        needsLocalNetwork = !LocalNetwork.isGranted(this)
        if (!needsLocalNetwork && SyncService.isRunning) SyncEngine.start(this)
    }

    /** Ask again, or open the app's settings if Android won't show the prompt any more. */
    private fun allowLocalNetwork() {
        if (shouldShowRequestPermissionRationale(LocalNetwork.PERMISSION) || !askedLocalNetworkBefore()) {
            permissions.launch(arrayOf(LocalNetwork.PERMISSION))
        } else {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        }
    }

    private fun askedLocalNetworkBefore(): Boolean {
        val prefs = getSharedPreferences("clipit-ui", MODE_PRIVATE)
        val asked = prefs.getBoolean("asked_local_network", false)
        prefs.edit().putBoolean("asked_local_network", true).apply()
        return asked
    }

    /** The activity is focused here, so reading the clipboard is allowed. */
    private fun readClipboard(): String? {
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrEmpty()) Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show()
        return text?.takeIf { it.isNotEmpty() }
    }

    private fun sendText(text: String) {
        SyncEngine.broadcast(text) { n ->
            Toast.makeText(this, if (n > 0) "Sent to $n device(s)" else "No paired device connected", Toast.LENGTH_SHORT).show()
        }
    }
}

/** Aqua on near-black, used in light and dark system modes alike. */
private val Aqua = Color(0xFF2EE6F0)
private val ClipItColors = darkColorScheme(
    primary = Aqua,
    onPrimary = Color(0xFF00191B),
    primaryContainer = Color(0xFF00363A),
    onPrimaryContainer = Color(0xFFA6F5FA),
    secondaryContainer = Color(0xFF0E3A3E),
    onSecondaryContainer = Color(0xFFB9F2F6),
    background = Color(0xFF050708),
    onBackground = Color(0xFFE3ECEE),
    surface = Color(0xFF050708),
    onSurface = Color(0xFFE3ECEE),
    onSurfaceVariant = Color(0xFF8FA3A8),
    surfaceContainerLowest = Color(0xFF030405),
    surfaceContainerLow = Color(0xFF0A0E10),
    surfaceContainer = Color(0xFF0C1214),
    surfaceContainerHigh = Color(0xFF10171A),
    surfaceContainerHighest = Color(0xFF131C1F),
    outline = Color(0xFF3A4A4E),
    outlineVariant = Color(0xFF1E2A2D),
    error = Color(0xFFFF6B6B),
)

/** One row in the Devices tab: a known (paired) device or an unknown one on the network. */
private data class DeviceRow(
    val id: String,
    val name: String,
    val platform: String,
    val detail: String,
    val conn: UiConn?,
    val online: Boolean,
    val paused: Boolean,
)

private enum class KnownStatus(val label: String) { CONNECTED("Connected"), CONNECTING("Connecting…"), DISCONNECTED("Disconnected"), OFFLINE("Not on this Wi-Fi") }

private fun DeviceRow.knownStatus() = when {
    conn?.status == ConnStatus.READY -> KnownStatus.CONNECTED
    paused -> KnownStatus.DISCONNECTED
    conn != null || online -> KnownStatus.CONNECTING
    else -> KnownStatus.OFFLINE
}

private fun knownRows(s: UiState) = s.trusted.map { t ->
    val conn = s.connections.firstOrNull { it.peerId == t.id }
    val found = s.discovered.firstOrNull { it.id == t.id }
    DeviceRow(t.id, t.name, t.platform, found?.host ?: conn?.addr ?: "", conn, found != null, t.id in s.paused)
}

/** Devices on the network that aren't paired, plus any that dialed us to pair. */
private fun unknownRows(s: UiState): List<DeviceRow> {
    val known = s.trusted.map { it.id }.toSet()
    val rows = LinkedHashMap<String, DeviceRow>()
    s.discovered.filter { it.id !in known }.forEach { d ->
        rows[d.id] = DeviceRow(d.id, d.name, d.platform, d.host, s.connections.firstOrNull { it.peerId == d.id }, true, false)
    }
    s.connections.filter { it.peerId != null && it.peerId !in known && it.peerId !in rows }.forEach { c ->
        rows[c.peerId!!] = DeviceRow(c.peerId, c.name ?: c.addr, c.platform ?: "", c.addr, c, false, false)
    }
    return rows.values.toList()
}

@Composable
private fun Screen(
    s: UiState,
    needsLocalNetwork: Boolean,
    onAllowLocalNetwork: () -> Unit,
    onSend: (String) -> Unit,
    onPaste: () -> String?,
    requestedTab: Int?,
    onTabHandled: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val clipsUi = rememberSaveable(saver = ClipsUi.Saver) { ClipsUi() }
    val pending = s.connections.count { it.status == ConnStatus.NEEDS_APPROVAL }
    // A pairing request needs the user, so bring them to it.
    LaunchedEffect(pending) { if (pending > 0) tab = 1 }
    LaunchedEffect(requestedTab) { requestedTab?.let { tab = it; onTabHandled() } }

    val widthDp = LocalConfiguration.current.screenWidthDp
    val wide = widthDp >= 600      // tablets, foldables, landscape phones: side rail
    val expanded = widthDp >= 900  // big tablets: devices and log side by side

    if (!wide) {
        Scaffold(bottomBar = { BottomNav(tab, pending) { tab = it } }) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (needsLocalNetwork) item { LocalNetworkBanner(onAllowLocalNetwork) }
                item { TitleBlock(if (tab == 0) "Clips" else "Devices", s) }
                if (tab == 0) clipsTab(s, clipsUi, onSend, onPaste) else devicesTab(s, withLog = true)
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
        return
    }

    // Wide screens: a navigation rail and a centred column, like the desktop app,
    // instead of controls stretched edge to edge.
    Scaffold { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            SideRail(tab, pending) { tab = it }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                if (tab == 1 && expanded) {
                    Row(
                        Modifier.widthIn(max = 1100.dp).fillMaxSize().padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        LazyColumn(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (needsLocalNetwork) item { LocalNetworkBanner(onAllowLocalNetwork) }
                            item { TitleBlock("Devices", s) }
                            devicesTab(s, withLog = false)
                            item { Spacer(Modifier.height(24.dp)) }
                        }
                        Column(Modifier.weight(0.85f).padding(top = 76.dp)) {
                            Header("Connection log")
                            Spacer(Modifier.height(8.dp))
                            TerminalLog(s.events)
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.widthIn(max = 680.dp).fillMaxSize().padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (needsLocalNetwork) item { LocalNetworkBanner(onAllowLocalNetwork) }
                        item { TitleBlock(if (tab == 0) "Clips" else "Devices", s) }
                        if (tab == 0) clipsTab(s, clipsUi, onSend, onPaste) else devicesTab(s, withLog = true)
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomNav(tab: Int, pending: Int, onSelect: (Int) -> Unit) {
    NavigationBar {
        NavigationBarItem(selected = tab == 0, onClick = { onSelect(0) }, icon = { NavIcon(tab == 0, R.drawable.ion_clips, R.drawable.ion_clips_outline) }, label = { Text("Clips") })
        NavigationBarItem(selected = tab == 1, onClick = { onSelect(1) }, icon = { DevicesGlyph(pending, tab == 1) }, label = { Text("Devices") })
    }
}

@Composable
private fun SideRail(tab: Int, pending: Int, onSelect: (Int) -> Unit) {
    NavigationRail(
        header = {
            Box(
                Modifier.padding(top = 16.dp, bottom = 12.dp).size(44.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) { Text("C", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 20.sp) }
        },
    ) {
        NavigationRailItem(selected = tab == 0, onClick = { onSelect(0) }, icon = { NavIcon(tab == 0, R.drawable.ion_clips, R.drawable.ion_clips_outline) }, label = { Text("Clips") })
        Spacer(Modifier.height(8.dp))
        NavigationRailItem(selected = tab == 1, onClick = { onSelect(1) }, icon = { DevicesGlyph(pending, tab == 1) }, label = { Text("Devices") })
    }
}

@Composable
private fun DevicesGlyph(pending: Int, selected: Boolean) {
    val icon = @Composable { NavIcon(selected, R.drawable.ion_devices, R.drawable.ion_devices_outline) }
    if (pending > 0) BadgedBox(badge = { Badge { Text("$pending") } }) { icon() } else icon()
}

@Composable
/** iOS-style tab icon (Ionicons): filled when selected, outlined otherwise. */
private fun NavIcon(selected: Boolean, filled: Int, outline: Int) =
    Icon(painterResource(if (selected) filled else outline), null, Modifier.size(22.dp))

@Composable
private fun LocalNetworkBanner(onAllow: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("Allow Nearby devices", fontWeight = FontWeight.SemiBold)
            Text(
                "Clip It needs this permission to find and talk to your other devices on this Wi-Fi.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = onAllow) { Text("Allow") }
            }
        }
    }
}

@Composable
private fun TitleBlock(title: String, s: UiState) {
    Column(Modifier.padding(top = 12.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(if (s.running) okColor() else MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(6.dp))
            Text(
                "${s.myName} · ${if (s.running) "online" else "stopped"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Clips are shown a page at a time; the next page loads as the list's end scrolls into view. */
private const val CLIPS_PAGE = 10

/** Composer draft plus the history's search, filter and sort. */
private class ClipsUi(
    draft: String = "",
    query: String = "",
    direction: String? = null,
    device: String? = null,
    newestFirst: Boolean = true,
) {
    var draft by mutableStateOf(draft)
    private var _query by mutableStateOf(query)
    private var _direction by mutableStateOf(direction)
    private var _device by mutableStateOf(device)
    private var _newestFirst by mutableStateOf(newestFirst)

    /** How many clips are shown; a new search, filter or sort starts again from the first page. */
    var shownCount by mutableIntStateOf(CLIPS_PAGE)

    var query: String get() = _query; set(v) { if (v != _query) { _query = v; shownCount = CLIPS_PAGE } }
    var direction: String? get() = _direction; set(v) { if (v != _direction) { _direction = v; shownCount = CLIPS_PAGE } } // null, "in" or "out"
    var device: String? get() = _device; set(v) { if (v != _device) { _device = v; shownCount = CLIPS_PAGE } }
    var newestFirst: Boolean get() = _newestFirst; set(v) { if (v != _newestFirst) { _newestFirst = v; shownCount = CLIPS_PAGE } }

    val filtering get() = direction != null || device != null || !newestFirst

    fun apply(all: List<HistoryItem>): List<HistoryItem> {
        val q = query.trim()
        val out = all.filter {
            (direction == null || it.direction == direction) &&
                (device == null || it.device.split(", ").contains(device)) &&
                (q.isEmpty() || it.text.contains(q, ignoreCase = true) || it.device.contains(q, ignoreCase = true))
        }
        return if (newestFirst) out else out.reversed()
    }

    fun clear() { query = ""; direction = null; device = null; newestFirst = true }

    companion object {
        val Saver = listSaver<ClipsUi, Any?>(
            save = { listOf(it.draft, it.query, it.direction, it.device, it.newestFirst) },
            restore = { ClipsUi(it[0] as String, it[1] as String, it[2] as String?, it[3] as String?, it[4] as Boolean) },
        )
    }
}

private fun LazyListScope.clipsTab(s: UiState, ui: ClipsUi, onSend: (String) -> Unit, onPaste: () -> String?) {
    item { Composer(ui, onSend, onPaste) }
    item { SearchRow(s, ui) }
    val shown = ui.apply(s.history)
    if (ui.query.isNotBlank() || ui.filtering) item {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${shown.size} of ${s.history.size} clips",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { ui.clear() }) { Text("Clear") }
        }
    } else item { Header("Recent") }
    if (s.history.isEmpty()) item { Empty("Clips you send and receive show up here.") }
    else if (shown.isEmpty()) item { Empty("No clips match.") }
    val page = shown.take(ui.shownCount)
    items(page, key = { it.id }) { h -> ClipCard(h.direction == "in", h.device, shortTime(h.ts), h.text) }
    if (shown.size > page.size) item(key = "load-more") {
        // Composed only once it scrolls into view: then the next page is added.
        LaunchedEffect(page.size, shown.size) { ui.shownCount = page.size + CLIPS_PAGE }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
    item { KeyboardBetaCard() }
    item { AnalyticsToggle() }
}

/** Type or paste text, then send it to every connected device. */
@Composable
private fun Composer(ui: ClipsUi, onSend: (String) -> Unit, onPaste: () -> String?) {
    Card(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
            IconButton(onClick = { onPaste()?.let { ui.draft = it } }) {
                Icon(painterResource(R.drawable.ic_paste), "Paste clipboard", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextField(
                value = ui.draft,
                onValueChange = { ui.draft = it },
                placeholder = { Text("Type or paste text to send") },
                maxLines = 6,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(
                onClick = { onSend(ui.draft); ui.draft = "" },
                enabled = ui.draft.isNotEmpty(),
                modifier = Modifier.padding(bottom = 4.dp),
            ) { Icon(painterResource(R.drawable.ic_send), "Send", Modifier.size(20.dp)) }
        }
    }
    Text(
        "Tip: the \"Send clipboard\" Quick Settings tile and Share → Clip It send without opening the app.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp),
    )
}

/** Search field; filters and sort hide behind the tune button since they're rarely used. */
@Composable
private fun SearchRow(s: UiState, ui: ClipsUi) {
    var menu by remember { mutableStateOf(false) }
    val devices = remember(s.history) { s.history.flatMap { it.device.split(", ") }.distinct().sorted() }
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value = ui.query,
            onValueChange = { ui.query = it },
            placeholder = { Text("Search clips") },
            singleLine = true,
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), null, Modifier.size(20.dp)) },
            trailingIcon = if (ui.query.isNotEmpty()) {
                { IconButton(onClick = { ui.query = "" }) { Icon(painterResource(R.drawable.ic_close), "Clear search", Modifier.size(18.dp)) } }
            } else null,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ),
            modifier = Modifier.weight(1f).height(52.dp),
        )
        Spacer(Modifier.width(6.dp))
        Box {
            IconButton(onClick = { menu = true }) {
                if (ui.filtering) BadgedBox(badge = { Badge() }) { Icon(painterResource(R.drawable.ic_tune), "Filter and sort") }
                else Icon(painterResource(R.drawable.ic_tune), "Filter and sort", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                MenuLabel("Show")
                MenuChoice("All clips", ui.direction == null) { ui.direction = null }
                MenuChoice("Received", ui.direction == "in") { ui.direction = "in" }
                MenuChoice("Sent", ui.direction == "out") { ui.direction = "out" }
                if (devices.isNotEmpty()) {
                    HorizontalDivider()
                    MenuLabel("Device")
                    MenuChoice("Any device", ui.device == null) { ui.device = null }
                    devices.forEach { d -> MenuChoice(d, ui.device == d) { ui.device = d } }
                }
                HorizontalDivider()
                MenuLabel("Sort")
                MenuChoice("Newest first", ui.newestFirst) { ui.newestFirst = true }
                MenuChoice("Oldest first", !ui.newestFirst) { ui.newestFirst = false }
            }
        }
        RetentionButton(s.retentionDays)
    }
}

/** Sets how old clips get before they're deleted: 1 day by default, or any number of days. */
@Composable
private fun RetentionButton(days: Int) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.ic_history), "Auto-delete old clips", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!open) return
    var input by remember { mutableStateOf(days.toString()) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..Retention.MAX_DAYS
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Delete old clips") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Clips older than this are deleted from this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 7, 30).forEach { d ->
                        FilterChip(selected = parsed == d, onClick = { input = d.toString() }, label = { Text(if (d == 1) "1 day" else "$d days") })
                    }
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { v -> input = v.filter(Char::isDigit).take(4) },
                    label = { Text("Older than") },
                    suffix = { Text("days") },
                    singleLine = true,
                    isError = !valid,
                    supportingText = { if (!valid) Text("Enter 1 to ${Retention.MAX_DAYS} days") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { SyncEngine.setRetentionDays(parsed!!); open = false }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    )
}

@Composable
private fun MenuLabel(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
)

@Composable
private fun MenuChoice(text: String, selected: Boolean, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(text) },
    onClick = onClick,
    leadingIcon = {
        if (selected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        else Spacer(Modifier.size(18.dp))
    },
)

private fun LazyListScope.devicesTab(s: UiState, withLog: Boolean) {
    val known = knownRows(s)
    val unknown = unknownRows(s)

    item { Header("Known devices") }
    if (known.isEmpty()) item { Empty("Devices you pair with show up here and reconnect on their own.") }
    items(known, key = { "k-" + it.id }) { KnownDeviceCard(it) }

    item { Header("Unknown devices") }
    if (unknown.isEmpty()) item { Empty("Searching this Wi-Fi… Open Clip It on another device to pair it.") }
    items(unknown, key = { "u-" + it.id }) { UnknownDeviceCard(it) }

    if (withLog) {
        item { Header("Connection log") }
        item { TerminalLog(s.events) }
    }
}

@Composable
private fun KnownDeviceCard(d: DeviceRow) {
    var confirmForget by remember { mutableStateOf(false) }
    val status = d.knownStatus()
    val dotColor = when (status) {
        KnownStatus.CONNECTED -> okColor()
        KnownStatus.CONNECTING -> warnColor()
        else -> MaterialTheme.colorScheme.outline
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(d.platform)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(dotColor)
                        Spacer(Modifier.width(6.dp))
                        Text(status.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { confirmForget = true }) {
                    Text("Forget", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.width(4.dp))
                when (status) {
                    KnownStatus.CONNECTED, KnownStatus.CONNECTING ->
                        OutlinedButton(onClick = { SyncEngine.disconnect(d.id) }) { Text("Disconnect") }
                    KnownStatus.DISCONNECTED ->
                        Button(onClick = { SyncEngine.connect(d.id) }) { Text("Connect") }
                    KnownStatus.OFFLINE -> {}
                }
            }
        }
    }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Forget ${d.name}?") },
            text = { Text("It moves to Unknown devices. You'll need to compare codes to pair it again.") },
            confirmButton = {
                TextButton(onClick = { confirmForget = false; SyncEngine.forget(d.id) }) {
                    Text("Forget", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun UnknownDeviceCard(d: DeviceRow) {
    val c = d.conn
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlatformBadge(d.platform)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(d.platform, d.detail).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when (c?.status) {
                    null -> FilledTonalButton(onClick = { SyncEngine.pair(d.id) }) { Text("Pair") }
                    ConnStatus.NEEDS_APPROVAL -> {}
                    else -> Text(c.status.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (c?.status == ConnStatus.NEEDS_APPROVAL && c.code != null) {
                Text(
                    "Check the same code shows on ${d.name}:",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    c.code.chunked(3).joinToString(" "),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 30.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    OutlinedButton(onClick = { SyncEngine.rejectPair(c.key) }) { Text("Reject") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { SyncEngine.acceptPair(c.key) }) { Text("Accept") }
                }
            }
        }
    }
}

/** Device-type icon in a rounded, iOS-style tile. */
@Composable
private fun PlatformBadge(platform: String) {
    val icon = when (platform.lowercase()) {
        "ios", "android" -> R.drawable.ion_phone
        "macos", "mac" -> R.drawable.ion_devices_outline
        else -> R.drawable.ion_desktop
    }
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), platform, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) }
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(8.dp).background(color, CircleShape))

@Composable
private fun okColor() = Color(0xFF4ADE80)

@Composable
private fun warnColor() = Color(0xFFF0B455)

private val TermBg = Color(0xFF0D1117)
private val TermText = Color(0xFFC9D1D9)
private val TermDim = Color(0xFF6E7681)
private val TermGreen = Color(0xFF3FB950)
private val TermRed = Color(0xFFF85149)
private val TermYellow = Color(0xFFD29922)
private val TermCyan = Color(0xFF79C0FF)

/**
 * The connection log as a small terminal. It grows to [lines] lines, then scrolls
 * (lazily) for the rest of the last day; long lines scroll sideways together.
 */
@Composable
private fun TerminalLog(events: List<HistoryItem>, lines: Int = 15) {
    val lineHeight = 20.dp
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(TermBg)
            .border(1.dp, Color(0xFF30363D), RoundedCornerShape(12.dp)),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(TermRed, TermYellow, TermGreen).forEach {
                Box(Modifier.size(9.dp).background(it, CircleShape)); Spacer(Modifier.width(5.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text("clipit — last 24h", color = TermDim, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("${events.size}", color = TermDim, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF30363D)))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            val minWidth = maxWidth
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                LazyColumn(
                    Modifier.widthIn(min = minWidth).heightIn(max = lineHeight * lines).padding(horizontal = 12.dp),
                    state = rememberLazyListState(),
                ) {
                    if (events.isEmpty()) item {
                        Text("$ waiting for devices…", color = TermDim, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                    }
                    items(events) { e -> TerminalLine(e, lineHeight) }
                }
            }
        }
    }
}

@Composable
private fun TerminalLine(e: HistoryItem, lineHeight: androidx.compose.ui.unit.Dp) {
    val color = when {
        e.text.startsWith("Disconnected") || e.text.startsWith("Forgotten") -> TermRed
        e.text.contains("onnected") -> TermGreen
        e.text.startsWith("Pairing") -> TermYellow
        else -> TermText
    }
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = TermDim)) { append(logTime(e.ts)); append(" ") }
            withStyle(SpanStyle(color = TermCyan)) { append(e.device); append(" ") }
            withStyle(SpanStyle(color = color)) { append(e.text) }
        },
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.height(lineHeight),
    )
}

private fun shortTime(ts: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))

private fun logTime(ts: Long): String = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(Date(ts))

@Composable
private fun Header(text: String) = Text(
    text,
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(top = 16.dp),
)

@Composable
private fun Empty(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ClipCard(incoming: Boolean, device: String, time: String, text: String) {
    val ok = okColor()
    val tint = if (incoming) ok else MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val long = text.length > 280 || text.count { it == '\n' } >= 6
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(20.dp).background(tint.copy(alpha = 0.15f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (incoming) R.drawable.ion_arrow_down else R.drawable.ion_arrow_up),
                        if (incoming) "Received" else "Sent",
                        Modifier.size(12.dp),
                        tint = tint,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    buildAnnotatedString {
                        append(if (incoming) "From " else "To ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) { append(device) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = {
                    // A local copy only: Android doesn't send clipboard changes on its own.
                    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Clip It", text))
                    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(painterResource(R.drawable.ic_copy), "Copy", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // Long-press to select any part of the text.
            SelectionContainer(Modifier.padding(end = 8.dp)) {
                Text(
                    text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (long) TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(horizontal = 0.dp)) {
                Text(if (expanded) "Show less" else "Show more", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Opt-out for anonymous usage stats and crash reports. Never includes clipboard text or device names. */
@Composable
private fun AnalyticsToggle() {
    var on by remember { mutableStateOf(Analytics.isEnabled()) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Share usage stats and crash reports", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Anonymous counts like \"clip sent\", and crash details. Never your clipboard or device names.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = { on = it; Analytics.setEnabled(it) })
    }
}

/**
 * Opt-in card for the Clip It keyboard. It is labelled beta and asks for a
 * confirmation before sending the user to Android's keyboard settings.
 */
@Composable
private fun KeyboardBetaCard() {
    val context = LocalContext.current
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    var state by remember { mutableStateOf(keyboardState(context)) }
    var confirm by remember { mutableStateOf(false) }
    var autoSend by remember { mutableStateOf(ClipKeyboardService.autoSendEnabled(context)) }
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) state = keyboardState(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Card(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ms_keyboard), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Clip It Keyboard", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    "BETA",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Black,
                    modifier = Modifier.background(warnColor(), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Text(
                "Experimental. While Clip It Keyboard is your keyboard, everything you copy goes to your paired devices automatically. " +
                    "It's a basic keyboard for now (no autocorrect or swipe typing). The one-tap send keeps working either way.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Privacy: the keyboard never stores or sends what you type. It reads the clipboard only when it changes, " +
                    "and skips copies marked sensitive, such as passwords.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (state) {
                KeyboardState.OFF -> OutlinedButton(onClick = { confirm = true }) { Text("Try the beta keyboard") }
                KeyboardState.ENABLED -> {
                    Text("Turned on, but not your current keyboard.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker()
                    }) { Text("Switch keyboard") }
                }
                KeyboardState.ACTIVE -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Send copies automatically", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = autoSend, onCheckedChange = {
                        autoSend = it
                        context.getSharedPreferences(ClipKeyboardService.PREFS, android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean(ClipKeyboardService.KEY_AUTO_SEND, it).apply()
                    })
                }
            }
        }
    }

    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Beta feature") },
        text = {
            Text(
                "Clip It Keyboard is experimental and may have bugs. To use it, turn it on in Android's keyboard settings, " +
                    "then pick it as your keyboard. Android will warn that a keyboard can see what you type: Clip It never stores or sends it. " +
                    "You can switch back to your usual keyboard at any time."
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Not now") } },
    )
}

private enum class KeyboardState { OFF, ENABLED, ACTIVE }

private fun keyboardState(context: android.content.Context): KeyboardState {
    val imm = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
    val enabled = imm.enabledInputMethodList.any { it.packageName == context.packageName }
    if (!enabled) return KeyboardState.OFF
    val current = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
    return if (current.startsWith(context.packageName + "/")) KeyboardState.ACTIVE else KeyboardState.ENABLED
}
