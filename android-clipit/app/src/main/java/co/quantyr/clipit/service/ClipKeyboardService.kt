package co.quantyr.clipit.service

import android.annotation.SuppressLint
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import co.quantyr.clipit.core.AutoSendPolicy
import co.quantyr.clipit.core.SyncEngine
import co.quantyr.clipit.ui.Appearance

/**
 * Clipward keyboard (beta). A simple keyboard whose real job is automatic
 * phone → desktop sync: Android lets the default keyboard read the clipboard, so
 * while it is the selected keyboard, every copy is sent to paired devices without a tap.
 *
 * Privacy: it never stores, logs or sends what you type. It only reads the clipboard
 * when the clipboard changes, and skips clips marked sensitive (e.g. passwords).
 */
class ClipKeyboardService : InputMethodService() {
    companion object {
        private const val TAG = "ClipIt/Keyboard"
        const val PREFS = "clipit_keyboard"
        const val KEY_AUTO_SEND = "auto_send"

        fun autoSendEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_SEND, true)

        private val LETTERS = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        private val SYMBOLS = listOf("1234567890", "@#\$_&-+()/", "*\"':;!?")
    }

    private enum class Shift { OFF, ONCE, LOCK }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var clipboard: ClipboardManager
    private var root: LinearLayout? = null
    private var status: TextView? = null
    /** The app's colors; read again each time the keyboard opens, in case they changed. */
    private lateinit var colors: ColorScheme
    private var symbols = false
    private var shift = Shift.OFF

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { onClipboardChanged() }

    override fun onCreate() {
        super.onCreate()
        SyncEngine.init(this)
        if (!SyncService.isRunning) {
            runCatching { SyncService.start(this) }.onFailure { Log.w(TAG, "could not start sync service", it) }
        }
        clipboard = getSystemService(ClipboardManager::class.java)
        clipboard.addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        clipboard.removePrimaryClipChangedListener(clipListener)
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------- clipboard auto-send ----------------

    private fun onClipboardChanged() {
        val clip = runCatching { clipboard.primaryClip }.getOrNull() ?: return
        if (clip.itemCount == 0) return
        val sensitive = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        val text = clip.getItemAt(0).coerceToText(this)?.toString()
        if (!AutoSendPolicy.shouldSend(text, SyncEngine.lastSyncedText, autoSendEnabled(this), sensitive)) return
        if (SyncEngine.readyPeerCount() == 0) {
            showStatus("Copied. No paired device connected"); return
        }
        SyncEngine.broadcast(text!!, "keyboard") { count ->
            showStatus(if (count > 0) "Copied and sent to $count device${if (count > 1) "s" else ""}" else "No paired device connected")
        }
    }

    private fun showStatus(text: String) {
        status?.text = text
        main.removeCallbacksAndMessages("status")
        main.postAtTime({ status?.text = idleStatus() }, "status", android.os.SystemClock.uptimeMillis() + 3000)
    }

    private fun idleStatus() =
        if (autoSendEnabled(this)) "Clipward keyboard (beta) · copies sync automatically"
        else "Clipward keyboard (beta) · auto-send is off"

    // ---------------- keyboard UI ----------------

    override fun onCreateInputView(): View {
        colors = Appearance.colorScheme(this)
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(6))
            // Keep the bottom row clear of the navigation bar / IME switcher.
            setOnApplyWindowInsetsListener { v, insets ->
                val bottom = androidx.core.view.WindowInsetsCompat.toWindowInsetsCompat(insets, v)
                    .getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
                v.setPadding(dp(4), dp(2), dp(4), dp(6) + bottom)
                insets
            }
        }
        root = r
        render()
        return r
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        colors = Appearance.colorScheme(this)
        symbols = false
        shift = if (autoCaps()) Shift.ONCE else Shift.OFF
        render()
    }

    private fun render() {
        val r = root ?: return
        r.removeAllViews()
        r.setBackgroundColor(colors.surfaceContainer.toArgb())
        // Dark buttons below a light keyboard, and the other way round.
        window?.window?.let {
            WindowCompat.getInsetsController(it, r).isAppearanceLightNavigationBars = colors.surfaceContainer.luminance() > 0.5f
        }
        status = TextView(this).apply {
            text = idleStatus()
            setTextColor(colors.onSurfaceVariant.toArgb())
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        }
        r.addView(status)

        val rows = if (symbols) SYMBOLS else LETTERS
        r.addView(row(rows[0].map { charKey(it) }))
        r.addView(row(rows[1].map { charKey(it) }, sidePad = if (symbols) 0f else 0.5f))
        r.addView(row(
            listOf(
                if (symbols) actionKey("=", 1.5f) { commit("=") } else actionKey(shiftLabel(), 1.5f, highlight = shift != Shift.OFF, spoken = shiftSpoken()) { cycleShift() },
            ) + rows[2].map { charKey(it) } + backspaceKey()
        ))
        r.addView(row(listOf(
            actionKey(if (symbols) "ABC" else "?123", 1.5f, spoken = if (symbols) "Letters" else "Symbols") { symbols = !symbols; render() },
            charKey(','),
            actionKey("space", 5f) { commit(" ") },
            charKey('.'),
            actionKey(enterLabel(), 1.5f, highlight = true, spoken = if (enterLabel() == "⏎") "Enter" else null) { enter() },
        )))
    }

    private fun row(keys: List<View>, sidePad: Float = 0f): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false // labels differ in size; keys must still line up
        if (sidePad > 0) addView(View(context), LinearLayout.LayoutParams(0, 1, sidePad))
        keys.forEach { addView(it) }
        if (sidePad > 0) addView(View(context), LinearLayout.LayoutParams(0, 1, sidePad))
    }

    private fun keyView(label: String, weight: Float, highlight: Boolean = false): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = if (label.length > 1) 14f else 20f
        setTextColor((if (highlight) colors.onPrimaryContainer else colors.onSurface).toArgb())
        typeface = Typeface.DEFAULT
        // Read outside apply: GradientDrawable has a `colors` of its own.
        val fill = if (highlight) colors.primaryContainer else colors.surfaceContainerHighest
        val key = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(fill.toArgb())
        }
        // Shows which key is pressed.
        background = RippleDrawable(ColorStateList.valueOf(colors.onSurface.copy(alpha = 0.2f).toArgb()), key, null)
        layoutParams = LinearLayout.LayoutParams(0, dp(48), weight).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) }
        isHapticFeedbackEnabled = true
    }

    private fun charKey(c: Char): View {
        val shown = if (!symbols && shift != Shift.OFF) c.uppercaseChar() else c
        return keyView(shown.toString(), 1f).apply {
            setOnClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                commit(shown.toString())
                if (shift == Shift.ONCE) { shift = Shift.OFF; render() }
            }
        }
    }

    /** [spoken] is what TalkBack says when the label is a symbol. */
    private fun actionKey(label: String, weight: Float, highlight: Boolean = false, spoken: String? = null, onTap: () -> Unit): View =
        keyView(label, weight, highlight).apply {
            contentDescription = spoken
            setOnClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                onTap()
            }
        }

    /** Backspace repeats while held. */
    @SuppressLint("ClickableViewAccessibility") // touch deletes on press; the click is for TalkBack
    private fun backspaceKey(): View = keyView("⌫", 1.5f).apply {
        contentDescription = "Delete"
        setOnClickListener { deleteOne() }
        val repeat = object : Runnable {
            override fun run() { deleteOne(); main.postDelayed(this, 50) }
        }
        setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    deleteOne(); main.postDelayed(repeat, 400); v.isPressed = true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(repeat); v.isPressed = false
                }
            }
            true
        }
    }

    private fun shiftLabel() = when (shift) { Shift.LOCK -> "⇪"; else -> "⇧" }

    private fun shiftSpoken() = when (shift) {
        Shift.OFF -> "Shift"
        Shift.ONCE -> "Shift, on"
        Shift.LOCK -> "Caps lock, on"
    }

    private fun cycleShift() {
        shift = when (shift) { Shift.OFF -> Shift.ONCE; Shift.ONCE -> Shift.LOCK; Shift.LOCK -> Shift.OFF }
        render()
    }

    private fun commit(text: String) {
        currentInputConnection?.commitText(text, 1)
        if (text == " " && shift == Shift.OFF && autoCaps()) { shift = Shift.ONCE; render() }
    }

    private fun deleteOne() {
        val ic = currentInputConnection ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) ic.commitText("", 1)
        else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
        }
    }

    private fun editorAction(): Int {
        val info = currentInputEditorInfo ?: return EditorInfo.IME_ACTION_NONE
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return EditorInfo.IME_ACTION_NONE
        return info.imeOptions and EditorInfo.IME_MASK_ACTION
    }

    private fun enterLabel() = when (editorAction()) {
        EditorInfo.IME_ACTION_GO -> "Go"
        EditorInfo.IME_ACTION_SEARCH -> "Search"
        EditorInfo.IME_ACTION_SEND -> "Send"
        EditorInfo.IME_ACTION_NEXT -> "Next"
        EditorInfo.IME_ACTION_DONE -> "Done"
        else -> "⏎"
    }

    private fun enter() {
        val ic = currentInputConnection ?: return
        when (val action = editorAction()) {
            EditorInfo.IME_ACTION_NONE, EditorInfo.IME_ACTION_UNSPECIFIED -> ic.commitText("\n", 1)
            else -> ic.performEditorAction(action)
        }
    }

    private fun autoCaps(): Boolean {
        val info = currentInputEditorInfo ?: return false
        if (info.inputType == 0) return false
        return (currentInputConnection?.getCursorCapsMode(info.inputType) ?: 0) != 0
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
