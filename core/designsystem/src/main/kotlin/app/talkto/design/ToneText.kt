package app.talkto.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.talkto.model.AnnotatedTranscript
import app.talkto.model.OrbTone
import app.talkto.model.ToneKind

private fun tint(tone: String): Color = (app.talkto.model.ToneColors.rgb(tone) ?: OrbTone.tint(tone)).let { Color(it.r, it.g, it.b) }

/**
 * "How it sounded": words inside an emotion or delivery span get a tinted highlight (Calm is the neutral voice and is not tinted),
 * emphasis is weight, a pause is a dot or a dash, a sound like a sigh is an italic mark, and one chip per tone heard sits above.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToneText(transcript: AnnotatedTranscript, textColor: Color, secondary: Color, modifier: Modifier = Modifier) {
    val tones = remember(transcript) { transcript.tokens.filter { it.kind == ToneKind.Text }.flatMap { listOf(it.emotion, it.delivery) }.filterNotNull().distinct() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (tones.isNotEmpty() || transcript.accent != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            tones.forEach { t ->
                Surface(shape = CircleShape, color = Color.Transparent, border = BorderStroke(1.dp, secondary.copy(alpha = 0.6f))) {
                    Row(Modifier.padding(start = 8.dp, end = 10.dp, top = 2.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(8.dp).background(tint(t), CircleShape))
                        Text(t, style = MaterialTheme.typography.labelMedium, color = textColor)
                    }
                }
            }
            transcript.accent?.takeIf { it.isNotBlank() }?.let { Text("Accent: " + it.replace('-', ' '), style = MaterialTheme.typography.labelMedium, color = secondary) }
        }
        Text(remember(transcript, textColor, secondary) { annotated(transcript, textColor, secondary) }, style = MaterialTheme.typography.bodyLarge, color = textColor)
    }
}

private fun annotated(t: AnnotatedTranscript, text: Color, secondary: Color): AnnotatedString = buildAnnotatedString {
    for (tok in t.tokens) when (tok.kind) {
        ToneKind.Pause -> withStyle(SpanStyle(color = secondary)) { append(if (tok.text == "long") " — " else " · ") }
        ToneKind.Event -> withStyle(SpanStyle(color = secondary, fontStyle = FontStyle.Italic, background = secondary.copy(alpha = 0.15f))) { append(" ${tok.text.replace('_', ' ').lowercase()} ") }
        ToneKind.Text -> {
            val tone = tok.emotion ?: tok.delivery?.takeIf { it != "Calm" }
            val weight = when (tok.emphasis) { 0 -> FontWeight.Normal; 1 -> FontWeight.SemiBold; 2 -> FontWeight.Bold; else -> FontWeight.ExtraBold }
            withStyle(SpanStyle(color = text, fontWeight = weight, background = tone?.let { tint(it).copy(alpha = 0.33f) } ?: Color.Unspecified)) { append(tok.text) }
        }
    }
}
