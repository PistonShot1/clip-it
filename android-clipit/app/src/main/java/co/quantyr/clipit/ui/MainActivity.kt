package co.quantyr.clipit.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import co.quantyr.clipit.R
import co.quantyr.clipit.core.ConnStatus
import co.quantyr.clipit.core.LocalNetwork
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.core.UiState
import co.quantyr.clipit.service.SyncService
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
        enableEdgeToEdge()
        Appearance.load(this)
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
            ClipwardTheme {
                val state by SyncEngine.state.collectAsState()
                val blocked by LocalNetwork.blocked.collectAsState()
                Screen(
                    state,
                    needsLocalNetwork = needsLocalNetwork || (blocked && !LocalNetwork.isGranted(this@MainActivity)),
                    onAllowLocalNetwork = ::allowLocalNetwork,
                    readClipboard = ::readClipboard,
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
        return text?.takeIf { it.isNotEmpty() }
    }
}

/** Primary destinations; the order is also what [MainActivity.EXTRA_TAB] refers to. */
private enum class Tab(val label: String, val icon: Int, val outline: Int) {
    CLIPS("Clips", R.drawable.md_clips, R.drawable.md_clips_outline),
    DEVICES("Devices", R.drawable.md_devices, R.drawable.md_devices_outline),
    SETTINGS("Settings", R.drawable.md_settings, R.drawable.md_settings_outline),
}

/** Pages one level below a tab. */
enum class SubPage(val title: String) {
    LOG("Connection log"),
    KEYBOARD("Clipward keyboard"),
    WAYS_TO_SEND("Ways to send"),
}

private data class Route(val tab: Tab, val page: SubPage?)

/** Shows a snackbar; a new one replaces the old instead of queueing behind it. */
class Notifier(private val launch: (suspend () -> Unit) -> Job, private val host: SnackbarHostState) {
    private var job: Job? = null

    fun show(message: String, action: String? = null, onAction: () -> Unit = {}) {
        job?.cancel()
        job = launch {
            val duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short
            if (host.showSnackbar(message, action, duration = duration) == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Screen(
    s: UiState,
    needsLocalNetwork: Boolean,
    onAllowLocalNetwork: () -> Unit,
    readClipboard: () -> String?,
    requestedTab: Int?,
    onTabHandled: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.CLIPS) }
    var page by rememberSaveable { mutableStateOf<SubPage?>(null) }
    val clipsUi = rememberSaveable(saver = ClipsUi.Saver) { ClipsUi() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val notifier = remember { Notifier({ block -> scope.launch { block() } }, snackbar) }
    val select: (Tab) -> Unit = { tab = it; page = null }

    val pending = s.connections.count { it.status == ConnStatus.NEEDS_APPROVAL }
    // A pairing request needs the user, so bring them to it.
    LaunchedEffect(pending) { if (pending > 0) select(Tab.DEVICES) }
    LaunchedEffect(requestedTab) {
        requestedTab?.let { i -> Tab.entries.getOrNull(i)?.let(select); onTabHandled() }
    }
    // Back goes up from a page, then to the first tab, then leaves the app.
    BackHandler(enabled = page != null || tab != Tab.CLIPS) { if (page != null) page = null else tab = Tab.CLIPS }

    val widthDp = LocalConfiguration.current.screenWidthDp
    val wide = widthDp >= 600      // Medium windows and up: side rail
    val expanded = widthDp >= 840  // Expanded windows: devices and log side by side

    Scaffold(
        // The app bars handle the status bar. The bottom includes the keyboard, so a snackbar
        // shown while typing sits above it (the navigation bar hides meanwhile).
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = { if (!wide && !WindowInsets.isImeVisible) BottomNav(tab, pending, select) },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            if (wide) SideRail(tab, pending, select)
            val saved = rememberSaveableStateHolder()
            AnimatedContent(
                targetState = Route(tab, page),
                // Material's "fade through", for moving between unrelated screens.
                transitionSpec = {
                    (fadeIn(tween(210, delayMillis = 90)) + scaleIn(tween(210, delayMillis = 90), initialScale = 0.96f))
                        .togetherWith(fadeOut(tween(90)))
                },
                label = "screen",
                modifier = Modifier.weight(1f),
            ) { route ->
                // Keeps each screen's scroll position while another one is showing.
                saved.SaveableStateProvider("${route.tab}/${route.page}") {
                    val banner: (@Composable () -> Unit)? =
                        if (needsLocalNetwork) { { LocalNetworkBanner(onAllowLocalNetwork) } } else null
                    when (route.page) {
                        SubPage.LOG -> Page(SubPage.LOG.title, onBack = { page = null }) { m -> LogPage(s.events, m) }
                        SubPage.KEYBOARD -> Page(SubPage.KEYBOARD.title, onBack = { page = null }) { m -> KeyboardPage(m) }
                        SubPage.WAYS_TO_SEND -> Page(SubPage.WAYS_TO_SEND.title, onBack = { page = null }) { m -> WaysToSendPage(m) }
                        null -> when (route.tab) {
                            Tab.CLIPS -> Page("Clips", status = s) { m ->
                                ClipsScreen(s, clipsUi, readClipboard, notifier, banner, m)
                            }
                            Tab.DEVICES -> Page("Devices", status = s, maxWidth = if (expanded) 1100 else 680) { m ->
                                DevicesScreen(s, sideLog = expanded, banner = banner, openLog = { page = SubPage.LOG }, modifier = m)
                            }
                            Tab.SETTINGS -> Page("Settings") { m ->
                                SettingsScreen(s, notifier, open = { page = it }, modifier = m)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** App bar plus a centered column: neither the title nor the content stretches across a tablet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(
    title: String,
    status: UiState? = null,
    onBack: (() -> Unit)? = null,
    maxWidth: Int = 680,
    content: @Composable (Modifier) -> Unit,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).nestedScroll(scroll.nestedScrollConnection)) {
        BoxWithConstraints {
            val side = ((this.maxWidth - maxWidth.dp) / 2).coerceAtLeast(0.dp)
            TopAppBar(
                title = {
                    Text(
                        title,
                        style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                },
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(painterResource(R.drawable.md_arrow_back), "Back") }
                },
                actions = { if (status != null) SyncStatus(status) },
                // Lines the title up with the content; the bar's color still fills the width.
                windowInsets = TopAppBarDefaults.windowInsets.add(WindowInsets(left = side, right = side)),
                scrollBehavior = scroll,
            )
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            content(Modifier.widthIn(max = maxWidth.dp).fillMaxSize())
        }
    }
}

@Composable
private fun SyncStatus(s: UiState) {
    val connected = s.connections.count { it.status == ConnStatus.READY }
    Row(Modifier.padding(end = 12.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        StatusDot(if (s.running && connected > 0) successColor else MaterialTheme.colorScheme.outline)
        Text(
            when {
                !s.running -> "Sync is off"
                connected == 0 -> "None connected"
                else -> "$connected connected"
            },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun BottomNav(tab: Tab, pending: Int, onSelect: (Tab) -> Unit) = NavigationBar {
    Tab.entries.forEach { t ->
        NavigationBarItem(selected = tab == t, onClick = { onSelect(t) }, icon = { NavIcon(t, tab == t, pending) }, label = { Text(t.label) })
    }
}

@Composable
private fun SideRail(tab: Tab, pending: Int, onSelect: (Tab) -> Unit) = NavigationRail {
    Spacer(Modifier.height(8.dp))
    Tab.entries.forEach { t ->
        NavigationRailItem(
            selected = tab == t,
            onClick = { onSelect(t) },
            icon = { NavIcon(t, tab == t, pending) },
            label = { Text(t.label) },
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

/** Filled when selected, outlined otherwise. Devices carries the count of pairing requests. */
@Composable
private fun NavIcon(tab: Tab, selected: Boolean, pending: Int) {
    val icon = @Composable { Icon(painterResource(if (selected) tab.icon else tab.outline), null, Modifier.size(24.dp)) }
    if (tab == Tab.DEVICES && pending > 0) BadgedBox(badge = { Badge { Text("$pending") } }) { icon() } else icon()
}

@Composable
private fun LocalNetworkBanner(onAllow: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Allow Nearby devices", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                "Clipward needs this permission to find and talk to your other devices on this Wi-Fi.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            Button(onClick = onAllow, modifier = Modifier.align(Alignment.End)) { Text("Allow") }
        }
    }
}
