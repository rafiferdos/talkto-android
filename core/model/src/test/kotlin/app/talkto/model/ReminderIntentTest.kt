package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class ReminderIntentTest {
    @ParameterizedTest @ValueSource(strings = [
        "remind me to call mom", "Remind me tomorrow", "please remind me about the bill", "set a reminder for 5 pm", "set an alarm for 6 am",
        "alert me when it is 5", "notify me at noon", "ping me tomorrow morning", "don't let me forget the keys", "do not let me forget",
        "add a reminder to pay rent", "reminder to buy milk", "মনে করিয়ে দিও", "কাল ১০টায় মনে করিয়ে দিবে", "রিমাইন্ড করো", "একটা অ্যালার্ম দাও",
        "mone koriye dio", "ami kal mone koriye dibe",
    ])
    fun `asks for an alert`(clause: String) { assertEquals(true, ReminderIntent.has(clause), clause) }

    @ParameterizedTest @ValueSource(strings = [
        "buy milk tomorrow", "call mom at 6 pm", "the reminder app is broken", "fix the alarm clock", "don't remind me", "no need to remind me",
        "I should remember to buy milk", "don't forget to renew the passport", "দুধ কিনতে হবে", "কাল সকাল ১০টায় ডাক্তার", "kal bazar korte hobe", "",
    ])
    fun `does not ask for an alert`(clause: String) { assertEquals(false, ReminderIntent.has(clause), clause) }

    @org.junit.jupiter.api.Test fun `the range covers the phrase and a following to`() {
        val s = "buy milk and remind me to call mom"
        val r = ReminderIntent.find(s)!!
        assertEquals("remind me to", s.substring(r.first, r.last + 1))
    }
}
