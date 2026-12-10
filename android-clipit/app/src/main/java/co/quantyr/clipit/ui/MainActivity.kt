package co.quantyr.clipit.ui

import android.Manifest
import android.content.ClipboardManager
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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.core.content.ContextCompat
import co.quantyr.clipit.core.ConnStatus
import co.quantyr.clipit.core.LocalNetwork
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.core.UiState
import co.quantyr.clipit.service.SyncService
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {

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
        SyncEngine.init(this)

        val missing = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) add(Manifest.permission.POST_NOTIFICATIONS)
            if (!LocalNetwork.isGranted(this@MainActivity)) add(LocalNetwork.PERMISSION)
        }
        needsLocalNetwork = !LocalNetwork.isGranted(this)
        if (missing.isNotEmpty()) permissions.launch(missing.toTypedArray()) else SyncService.start(this)

        setContent {
            val dark = isSystemInDarkTheme()
            val scheme = if (dark) darkColorScheme(primary = Color(0xFF8F87E6)) else lightColorScheme(primary = Color(0xFF534AB7))
            MaterialTheme(colorScheme = scheme) {
                val state by SyncEngine.state.collectAsState()
                val blocked by LocalNetwork.blocked.collectAsState()
                Scaffold { padding ->
                    Screen(
                        state,
                        Modifier.padding(padding),
                        needsLocalNetwork = needsLocalNetwork || (blocked && !LocalNetwork.isGranted(this@MainActivity)),
                        onAllowLocalNetwork = ::allowLocalNetwork,
                        onSend = ::sendClipboard,
                    )
                }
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
    private fun sendClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, "Clipboard is empty", Toast.LENGTH_SHORT).show(); return
        }
        SyncEngine.broadcast(text) { n ->
            Toast.makeText(this, if (n > 0) "Sent to $n device(s)" else "No paired device connected", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun Screen(
    s: UiState,
    modifier: Modifier,
    needsLocalNetwork: Boolean,
    onAllowLocalNetwork: () -> Unit,
    onSend: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val pending = s.connections.count { it.status == ConnStatus.NEEDS_APPROVAL }
    // A pairing request needs the user, so bring them to it.
    LaunchedEffect(pending) { if (pending > 0) tab = 1 }
    val clips = s.history.filter { it.direction != "info" }
    val events = s.history.filter { it.direction == "info" }
    val time = DateFormat.getTimeInstance(DateFormat.SHORT)

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (needsLocalNetwork) item {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Allow Nearby devices", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Clip It needs this permission to find and talk to your other devices on this Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(onClick = onAllowLocalNetwork) { Text("Allow") }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.padding(top = 8.dp))
            Text("Clip It", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${s.myName} · id ${s.myId.take(8)} · ${if (s.running) "running" else "stopped"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.padding(top = 12.dp))
            Button(onClick = onSend, modifier = Modifier.fillMaxWidth()) { Text("Send clipboard") }
            Text(
                "Tip: add the \"Send clipboard\" Quick Settings tile, or use Share → Clip It from any app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        item {
            TabRow(selectedTabIndex = tab, modifier = Modifier.padding(top = 12.dp)) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Clips") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = {
                    if (pending > 0) BadgedBox(badge = { Badge { Text("$pending") } }) { Text("Devices") }
                    else Text("Devices")
                })
            }
        }

        if (tab == 0) {
            if (clips.isEmpty()) item { Empty("Clips you send and receive show up here.") }
            items(clips) { h -> ClipCard(h.direction == "in", h.device, time.format(Date(h.ts)), h.text) }
        } else {
        item { Header("Connections") }
        if (s.connections.isEmpty()) item { Empty("No connections yet. Open Clip It on another device on the same Wi-Fi.") }
        items(s.connections, key = { it.key }) { c ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name ?: c.addr, fontWeight = FontWeight.SemiBold)
                            Text("${c.platform ?: ""} ${c.addr}", style = MaterialTheme.typography.bodySmall)
                        }
                        AssistChip(onClick = {}, label = { Text(c.status.label) })
                    }
                    if (c.status == ConnStatus.NEEDS_APPROVAL && c.code != null) {
                        Text("Make sure the same code shows on the other device:", style = MaterialTheme.typography.bodySmall)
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

        item { Header("Nearby (same Wi-Fi)") }
        if (s.discovered.isEmpty()) item { Empty("Searching…") }
        items(s.discovered, key = { "d-" + it.id + it.host }) { d ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(d.name, fontWeight = FontWeight.SemiBold)
                    Text("${d.platform} · ${d.host}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item { Header("Paired devices") }
        if (s.trusted.isEmpty()) item { Empty("None yet.") }
        items(s.trusted, key = { "t-" + it.id }) { t ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, fontWeight = FontWeight.SemiBold)
                        Text("${t.platform} · ${t.id.take(8)}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { SyncEngine.forget(t.id) }) { Text("Forget") }
                }
            }
        }

        item { Header("Connection log") }
        if (events.isEmpty()) item { Empty("No connection events yet.") }
        items(events) { h ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(h.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    "${h.device} · ${time.format(Date(h.ts))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        }
        item { Spacer(Modifier.padding(bottom = 24.dp)) }
    }
}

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
    val ok = if (isSystemInDarkTheme()) Color(0xFF5DCAA5) else Color(0xFF0F6E56)
    val tint = if (incoming) ok else MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(20.dp).background(tint.copy(alpha = 0.15f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) { Text(if (incoming) "↓" else "↑", color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(6.dp))
                Text(
                    buildAnnotatedString {
                        append(if (incoming) "From " else "To ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)) { append(device) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
