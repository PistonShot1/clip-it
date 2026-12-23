package co.quantyr.clipit.core

/**
 * When the Clipward keyboard should send a clipboard change on its own. Kept free of
 * Android classes so it can be unit tested.
 */
object AutoSendPolicy {
    /** Longest clip the keyboard sends automatically (larger copies need a tap). */
    const val MAX_CHARS = 100_000

    /**
     * [lastSynced] is the text Clipward last sent or received. A clip that just came
     * in from another device is written to this clipboard, which fires the change
     * listener again, so it must not be sent back.
     */
    fun shouldSend(text: String?, lastSynced: String?, enabled: Boolean, isSensitive: Boolean): Boolean {
        if (!enabled || isSensitive) return false
        if (text.isNullOrEmpty() || text.length > MAX_CHARS) return false
        return text != lastSynced
    }
}
