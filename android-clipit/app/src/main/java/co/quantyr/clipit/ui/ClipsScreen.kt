package co.quantyr.clipit.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import co.quantyr.clipit.R
import co.quantyr.clipit.core.HistoryItem
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.core.UiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

/** Clips are shown a page at a time; the next page loads as the list's end scrolls into view. */
private const val CLIPS_PAGE = 20

/** Composer draft plus the history's search, filter and sort. */
class ClipsUi(
    draft: String = "",
    query: String = "",
    direction: String? = null,
    device: String? = null,
    newestFirst: Boolean = true,
) {
    var draft by mutableStateOf(draft)
    /** True while a send is on its way, so a double tap can't send twice. */
    var sending by mutableStateOf(false)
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

@Composable
fun ClipsScreen(
    s: UiState,
    ui: ClipsUi,
    readClipboard: () -> String?,
    notifier: Notifier,
    banner: (@Composable () -> Unit)?,
    modifier: Modifier,
) {
    val shown = ui.apply(s.history)
    val page = shown.take(ui.shownCount)
    val today = LocalDate.now()
    val days = page.groupBy { dayOf(it.ts) }

    LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp)) {
        if (banner != null) item(key = "banner") { banner() }
        item(key = "composer") { Composer(ui, readClipboard, notifier) }
        if (s.history.isNotEmpty()) item(key = "search") { SearchAndFilters(s.history, ui) }
        if (ui.query.isNotBlank() || ui.filtering) item(key = "count") {
            Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${shown.size} of ${s.history.size} clips",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { ui.clear() }) { Text("Clear filters") }
            }
        }
        if (s.history.isEmpty()) item(key = "empty") {
            SupportingText("Clips you send and receive show up here.", Modifier.padding(top = 24.dp))
        } else if (shown.isEmpty()) item(key = "no-match") {
            SupportingText("No clips match.", Modifier.padding(top = 16.dp))
        }
        days.forEach { (day, clips) ->
            item(key = "day-$day") { SectionHeader(dayLabel(day, today), Modifier.animateItem()) }
            itemsIndexed(clips, key = { _, h -> h.id }) { i, h ->
                ClipRow(
                    h, groupShape(i, clips.size),
                    onDelete = {
                        if (SyncEngine.deleteClip(h.id)) notifier.show("Clip deleted", "Undo") { SyncEngine.restoreClip(h) }
                    },
                    modifier = Modifier.animateItem().padding(bottom = if (i < clips.lastIndex) GroupGap else 0.dp),
                )
            }
        }
        if (shown.size > page.size) item(key = "load-more") {
            // Composed only once it scrolls into view: then the next page is added.
            LaunchedEffect(page.size, shown.size) { ui.shownCount = page.size + CLIPS_PAGE }
            Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        }
    }
}

/** Type or paste text, then send it to every connected device. */
@Composable
private fun Composer(ui: ClipsUi, readClipboard: () -> String?, notifier: Notifier) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.Bottom) {
            IconButton(
                onClick = { readClipboard()?.let { ui.draft = it } ?: notifier.show("Clipboard is empty") },
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                Icon(painterResource(R.drawable.ic_paste), "Paste clipboard", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextField(
                value = ui.draft,
                onValueChange = { ui.draft = it },
                placeholder = { Text("Type or paste text to send") },
                maxLines = 6,
                colors = plainFieldColors(),
                modifier = Modifier.weight(1f),
            )
            FilledIconButton(
                onClick = {
                    val text = ui.draft
                    ui.sending = true
                    SyncEngine.broadcast(text) { n ->
                        ui.sending = false
                        if (n > 0) {
                            if (ui.draft == text) ui.draft = ""
                            notifier.show(if (n == 1) "Sent to 1 device" else "Sent to $n devices")
                        } else {
                            notifier.show("No device connected. Your text is still here.")
                        }
                    }
                },
                enabled = ui.draft.isNotEmpty() && !ui.sending,
                modifier = Modifier.padding(4.dp).size(48.dp),
            ) { Icon(painterResource(R.drawable.ic_send), "Send", Modifier.size(20.dp)) }
        }
    }
}

@Composable
private fun plainFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

@Composable
private fun SearchAndFilters(history: List<HistoryItem>, ui: ClipsUi) {
    val focus = LocalFocusManager.current
    Column {
        Surface(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            TextField(
                value = ui.query,
                onValueChange = { ui.query = it },
                placeholder = { Text("Search clips") },
                singleLine = true,
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
                trailingIcon = if (ui.query.isNotEmpty()) {
                    { IconButton(onClick = { ui.query = "" }) { Icon(painterResource(R.drawable.ic_close), "Clear search") } }
                } else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                colors = plainFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val devices = remember(history) { history.flatMap { it.device.split(", ") }.distinct().sorted() }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToggleChip("Received", ui.direction == "in") { ui.direction = if (ui.direction == "in") null else "in" }
            ToggleChip("Sent", ui.direction == "out") { ui.direction = if (ui.direction == "out") null else "out" }
            MenuChip(
                label = ui.device ?: "Any device",
                selected = ui.device != null,
                choices = listOf("Any device" to null) + devices.map { it to it },
                current = ui.device,
            ) { ui.device = it }
            MenuChip(
                label = if (ui.newestFirst) "Newest first" else "Oldest first",
                selected = !ui.newestFirst,
                choices = listOf("Newest first" to true, "Oldest first" to false),
                current = ui.newestFirst,
            ) { ui.newestFirst = it }
        }
    }
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(label) },
    leadingIcon = if (selected) {
        { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(FilterChipDefaults.IconSize)) }
    } else null,
)

@Composable
private fun <T> MenuChip(label: String, selected: Boolean, choices: List<Pair<String, T>>, current: T, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = selected,
            onClick = { open = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(painterResource(R.drawable.md_arrow_drop_down), null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { (text, value) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = { onPick(value); open = false },
                    leadingIcon = {
                        if (value == current) Icon(painterResource(R.drawable.ic_check), "Selected", tint = MaterialTheme.colorScheme.primary)
                        else Spacer(Modifier.size(24.dp))
                    },
                )
            }
        }
    }
}

/** One clip. Swipe left (or use TalkBack's actions menu) to delete it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ClipRow(h: HistoryItem, shape: Shape, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val delete by rememberUpdatedState(onDelete)
    // Always answers "no": the row leaves because the clip is gone from the list. A row that
    // stayed "dismissed" would come back blank after Undo, since its state is saved by key.
    val swipe = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) delete()
        false
    })
    SwipeToDismissBox(
        state = swipe,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Only while swiping: at rest, red would show through the row's smoothed corners.
            if (swipe.dismissDirection != SwipeToDismissBoxValue.Settled) Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer, shape).padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd,
            ) { Icon(painterResource(R.drawable.md_delete), null, tint = MaterialTheme.colorScheme.onErrorContainer) }
        },
        modifier = modifier.semantics {
            customActions = listOf(CustomAccessibilityAction("Delete clip") { delete(); true })
        },
    ) { ClipContent(h, shape) }
}

@Composable
private fun ClipContent(h: HistoryItem, shape: Shape) {
    val context = LocalContext.current
    val incoming = h.direction == "in"
    var expanded by rememberSaveable { mutableStateOf(false) }
    val long = h.text.length > 280 || h.text.count { it == '\n' } >= 6
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Surface(Modifier.fillMaxWidth(), shape = shape, color = groupColor) {
        Row(Modifier.heightIn(min = 64.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(if (incoming) R.drawable.md_arrow_downward else R.drawable.md_arrow_upward),
                        if (incoming) "Received" else "Sent",
                        Modifier.size(16.dp),
                        tint = muted,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        buildAnnotatedString {
                            append(if (incoming) "From " else "To ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)) { append(h.device) }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(timeOf(context, h.ts), style = MaterialTheme.typography.bodySmall, color = muted)
                }
                // Long-press to select any part of the text.
                SelectionContainer(Modifier.padding(top = 4.dp)) {
                    Text(
                        h.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        maxLines = if (expanded) Int.MAX_VALUE else 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (long) TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (expanded) "Show less" else "Show more")
                }
            }
            CopyButton(context, h.text)
        }
    }
}

@Composable
private fun CopyButton(context: Context, text: String) {
    // Android 13+ shows its own "copied" preview; older versions get a check mark instead.
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1500); copied = false } }
    IconButton(onClick = {
        // A local copy only: Android doesn't send clipboard changes on its own.
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Clipward", text))
        if (Build.VERSION.SDK_INT < 33) copied = true
    }) {
        Icon(
            painterResource(if (copied) R.drawable.ic_check else R.drawable.ic_copy),
            if (copied) "Copied" else "Copy",
            Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun dayOf(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}

/** Follows the phone's 12 or 24 hour setting. */
private fun timeOf(context: Context, ts: Long): String =
    android.text.format.DateFormat.getTimeFormat(context).format(Date(ts))
