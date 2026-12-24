package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FillersTest {
    /** What the models wrote for hums, laughs and mouth noises. */
    @Test fun a_sound_is_no_text() = listOf("Hmm.", "Umm", "Um...", "UMM", "mm, mm, mm", "Mmm, mm, mm.", "Hmm. Hmm.", "Um. Hmm. Ah.", "Umm, um, uh,", "Mm-hmm.", "Huh.", "Tiki, tiki, tick, tick.", "Tiki tiki tik tick.",
        "Tic tic tic tic", "Tick-tick-tick.", "La la la la.", "হুম।", "Ha ha ha ha", "hahahaha", "Haha.", "Hehehehe", "Ha ha.", "Ah, haha!", "হাহাহা", "হা হা হা।").forEach { assertEquals("", Fillers.drop(it, "en"), it) }

    @Test fun they_are_left_out_of_a_sentence() = listOf(
        "Um, so, uh, I think we should, um, start on Monday." to "So, I think we should start on Monday.",
        "Hello, uh, I hope things are going very well, and uh, um, I hope uh, maybe, uh, I don't know why, but um, I'm not feeling well." to "Hello, I hope things are going very well, and I hope maybe I don't know why, but I'm not feeling well.",
        "Okay, so, um, how are you?" to "Okay, so how are you?",
        "Start on Monday, um." to "Start on Monday.",
        "So, I think we should, hum, start on Monday." to "So, I think we should start on Monday.",
        "Is it, uh? Hmm. yes" to "Is it? Yes",
        "Tiki tiki tik tik send it to Anna." to "Send it to Anna.",
        "I need to um install the app" to "I need to install the app",
        "That is so funny. Ha ha ha! We should go." to "That is so funny. We should go.",
        "I told him, haha, no way" to "I told him no way",
    ).forEach { (heard, text) -> assertEquals(text, Fillers.drop(heard, "en")) }

    @Test fun real_words_stay_exactly_as_they_are() = listOf("Yes.", "No, no, no.", "Oh, I see.", "She was taken to the ER.", "The screw is 5 mm long.", "Uh-huh, that works.", "Tick the box.", "Play tic tac toe", "He he said no.",
        "The hum of the umbrella error", "The fans whirr, hum, and click.", "", "আমি ভালো আছি।", "Click click Save", "A  line\nand another", "Aha, that is it.", "Ha, got you").forEach { assertEquals(it, Fillers.drop(it, "en")) }

    @Test fun um_er_and_ha_are_words_elsewhere() {
        assertEquals("Er kommt um drei.", Fillers.drop("Er kommt um drei.", "de"))
        assertEquals("Eu tenho um livro.", Fillers.drop("Eu tenho um livro.", null))
        assertEquals("Er kommt um drei.", Fillers.drop("Ähm, er kommt um drei.", "de"))
        assertEquals("Ha comido ya.", Fillers.drop("Ha comido ya.", "es"))
        assertEquals("", Fillers.drop("Hmm.", "auto"))
    }

    @Test fun tags_of_an_annotated_text_stay() {
        assertEquals("[Sad]I hope [Pause_long] maybe[/Sad] [Accent='american-english']", Fillers.drop("[Sad]((Um)), I hope uh, [Pause_long] maybe[/Sad] [Accent='american-english']", "en"))
        assertEquals("", Fillers.drop("[Hmm] [Sigh] [Pause_medium] Hmm. [Accent='american-english']", "en"))
    }

    @Test fun whispers_descriptions_of_a_sound_go_and_brackets_of_a_text_stay() {
        listOf("(coughing)", "[laughs]", "[BLANK_AUDIO]", "(clears throat)", "*sigh*", "♪ ♪", "[ Silence ] (upbeat music)", "(crowd chattering)").forEach { assertEquals("", Fillers.unlabel(it), it) }
        assertEquals("Send it to Anna.", Fillers.unlabel("(coughing) Send it [laughs] to Anna."))
        listOf("Two (or three) people", "The room (next to the kitchen) is free", "5 * 3 * 2").forEach { assertEquals(it, Fillers.unlabel(it)) }
    }
}
