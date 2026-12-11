package co.quantyr.clipit

import co.quantyr.clipit.core.AutoSendPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoSendPolicyTest {
    @Test fun sendsNewCopy() = assertTrue(AutoSendPolicy.shouldSend("hello", "older", enabled = true, isSensitive = false))
    @Test fun sendsFirstCopy() = assertTrue(AutoSendPolicy.shouldSend("hello", null, enabled = true, isSensitive = false))
    @Test fun skipsEchoOfReceivedClip() = assertFalse(AutoSendPolicy.shouldSend("from mac", "from mac", enabled = true, isSensitive = false))
    @Test fun skipsWhenDisabled() = assertFalse(AutoSendPolicy.shouldSend("hello", null, enabled = false, isSensitive = false))
    @Test fun skipsSensitive() = assertFalse(AutoSendPolicy.shouldSend("hunter2", null, enabled = true, isSensitive = true))
    @Test fun skipsEmpty() = assertFalse(AutoSendPolicy.shouldSend("", null, enabled = true, isSensitive = false))
    @Test fun skipsHuge() = assertFalse(AutoSendPolicy.shouldSend("x".repeat(AutoSendPolicy.MAX_CHARS + 1), null, enabled = true, isSensitive = false))
}
