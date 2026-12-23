package co.quantyr.clipit.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import co.quantyr.clipit.core.Analytics
import co.quantyr.clipit.core.Retention
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.core.UiState
import co.quantyr.clipit.service.ClipKeyboardService

private val PagePadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)

@Composable
fun SettingsScreen(s: UiState, notifier: Notifier, open: (SubPage) -> Unit, modifier: Modifier) {
    val context = LocalContext.current
    var editRetention by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var analytics by remember { mutableStateOf(Analytics.isEnabled()) }

    LazyColumn(modifier, contentPadding = PagePadding) {
        item {
            SectionHeader("Sending")
            Group {
                LinkRow(
                    "Clipward keyboard", groupShape(0, 2), { open(SubPage.KEYBOARD) },
                    supporting = "Sends what you copy automatically while it's your keyboard", badge = "Beta",
                )
                LinkRow(
                    "Ways to send", groupShape(1, 2), { open(SubPage.WAYS_TO_SEND) },
                    supporting = "Quick Settings tile, Share menu, notification",
                )
            }
        }
        item {
            SectionHeader("History")
            Group {
                LinkRow("Delete clips after", groupShape(0, 2), { editRetention = true }, supporting = daysLabel(s.retentionDays))
                val shape = groupShape(1, 2)
                val canClear = s.history.isNotEmpty()
                GroupRow(
                    "Clear clip history", shape,
                    modifier = Modifier.clip(shape).clickable(enabled = canClear, role = Role.Button) { confirmClear = true },
                    titleColor = MaterialTheme.colorScheme.run { if (canClear) error else onSurface.copy(alpha = 0.38f) },
                )
            }
        }
        if (Appearance.wallpaperSupported) item {
            SectionHeader("Appearance")
            SwitchRow(
                "Use wallpaper colors", "Match Android's colors instead of Clipward's aqua",
                Appearance.wallpaperColors, groupShape(0, 1),
            ) { Appearance.setWallpaperColors(context, it) }
        }
        item {
            SectionHeader("Privacy")
            SwitchRow(
                "Share usage stats and crash reports",
                "Anonymous counts like \"clip sent\", and crash details. Never your clipboard or device names.",
                analytics, groupShape(0, 1),
            ) { analytics = it; Analytics.setEnabled(it) }
        }
    }

    if (editRetention) RetentionDialog(s.retentionDays) { editRetention = false }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear clip history?") },
        text = { Text("This deletes every clip saved on this device. Clips on your other devices stay.") },
        confirmButton = {
            TextButton(
                onClick = { confirmClear = false; SyncEngine.clearHistory(); notifier.show("Clip history cleared") },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Group(content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(GroupGap)) { content() }

private fun daysLabel(days: Int) = if (days == 1) "1 day" else "$days days"

/** Sets how old clips get before they're deleted: 1 day by default, or any number of days. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetentionDialog(days: Int, onClose: () -> Unit) {
    var input by remember { mutableStateOf(days.toString()) }
    val parsed = input.trim().toIntOrNull()
    val valid = parsed != null && parsed in 1..Retention.MAX_DAYS
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Delete old clips") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Clips older than this are deleted from this device.")
                // Wraps when the text is large.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 7, 30).forEach { d ->
                        FilterChip(selected = parsed == d, onClick = { input = d.toString() }, label = { Text(daysLabel(d)) })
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
            TextButton(enabled = valid, onClick = { SyncEngine.setRetentionDays(parsed!!); onClose() }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

// ---------------- pages ----------------

@Composable
fun WaysToSendPage(modifier: Modifier) {
    val ways = listOf(
        "Quick Settings tile" to "Swipe down twice, edit the tiles and add \"Send clipboard\". One tap sends whatever you last copied.",
        "Share menu" to "Select text in any app, tap Share and choose Clipward.",
        "Notification" to "While Clipward is syncing, tap \"Send clipboard\" on its notification.",
        "Clipward keyboard" to "While it's your keyboard, everything you copy is sent on its own.",
    )
    LazyColumn(modifier, contentPadding = PagePadding) {
        item { SupportingText("Android only lets the app on screen read the clipboard, so sending takes a tap. These work without opening Clipward.", Modifier.padding(vertical = 12.dp)) }
        item { Group { ways.forEachIndexed { i, (title, how) -> GroupRow(title, groupShape(i, ways.size), supporting = how) } } }
    }
}

private enum class KeyboardState { OFF, ENABLED, ACTIVE }

private fun keyboardState(context: Context): KeyboardState {
    val imm = context.getSystemService(InputMethodManager::class.java)
    val enabled = imm.enabledInputMethodList.any { it.packageName == context.packageName }
    if (!enabled) return KeyboardState.OFF
    val current = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
    return if (current.startsWith(context.packageName + "/")) KeyboardState.ACTIVE else KeyboardState.ENABLED
}

/**
 * Opt-in page for the Clipward keyboard. It is labelled beta and asks for a
 * confirmation before sending the user to Android's keyboard settings.
 */
@Composable
fun KeyboardPage(modifier: Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var state by remember { mutableStateOf(keyboardState(context)) }
    var confirm by remember { mutableStateOf(false) }
    var autoSend by remember { mutableStateOf(ClipKeyboardService.autoSendEnabled(context)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) state = keyboardState(context) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // The keyboard picker is a system window: this activity isn't paused, only unfocused.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) state = keyboardState(context) }

    LazyColumn(modifier, contentPadding = PagePadding) {
        item {
            SupportingText(
                "While Clipward is your keyboard, everything you copy goes to your paired devices automatically. " +
                    "It's experimental and basic for now, with no autocorrect or swipe typing.",
                Modifier.padding(vertical = 12.dp),
            )
        }
        item {
            when (state) {
                KeyboardState.OFF -> Button(onClick = { confirm = true }) { Text("Try the beta keyboard") }
                KeyboardState.ENABLED -> {
                    SupportingText("Turned on, but not your current keyboard.", Modifier.padding(bottom = 8.dp))
                    Button(onClick = { context.getSystemService(InputMethodManager::class.java).showInputMethodPicker() }) { Text("Switch keyboard") }
                }
                KeyboardState.ACTIVE -> SwitchRow("Send copies automatically", null, autoSend, groupShape(0, 1)) {
                    autoSend = it
                    context.getSharedPreferences(ClipKeyboardService.PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(ClipKeyboardService.KEY_AUTO_SEND, it).apply()
                }
            }
        }
        item {
            SectionHeader("Privacy")
            SupportingText(
                "The keyboard never stores or sends what you type. It reads the clipboard only when it changes, " +
                    "and skips copies marked sensitive, such as passwords.",
            )
        }
    }

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Beta feature") },
        text = {
            Text(
                "The Clipward keyboard is experimental and may have bugs. To use it, turn it on in Android's keyboard settings, " +
                    "then pick it as your keyboard. Android will warn that a keyboard can see what you type: Clipward never stores or sends it. " +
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
