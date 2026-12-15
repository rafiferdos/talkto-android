package app.talkto.design

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.model.LiveSegment
import app.talkto.model.LiveTranscript
import app.talkto.model.Rgb
import app.talkto.model.ToneStyle

private fun Rgb.toColor() = Color(r, g, b)

/**
 * One sentence as the person said it: a toned sentence sits on a solid background in its tone's colour with the tone's emoji pinned
 * to the top-start corner, a little above the text; a calm or untoned sentence is plain text. Test tags: `sentence`, `sentence-emoji`.
 */
@Composable
fun ToneSentence(text: String, tone: String?, textSize: TextUnit, plain: Color, modifier: Modifier = Modifier) {
    val look = ToneStyle.of(tone)
    if (look == null) {
        Text(text, modifier.testTag("sentence"), color = plain, fontSize = textSize, lineHeight = textSize * 1.18f, fontWeight = FontWeight.Medium)
        return
    }
    val pop by animateFloatAsState(1f, spring(0.55f, Spring.StiffnessMedium), label = "pop")
    val badge = textSize.value.dp * 0.95f
    Box(modifier.padding(top = badge * 0.7f, start = badge * 0.3f).scale(0.92f + 0.08f * pop).alpha(pop.coerceIn(0f, 1f)), contentAlignment = Alignment.TopStart) {
        Text(
            text,
            Modifier.testTag("sentence").background(look.bg.toColor(), RoundedCornerShape(textSize.value.dp * 0.55f)).padding(horizontal = textSize.value.dp * 0.45f, vertical = textSize.value.dp * 0.28f),
            color = look.fg.toColor(), fontSize = textSize, lineHeight = textSize * 1.18f, fontWeight = FontWeight.SemiBold,
        )
        Text(
            look.emoji,
            Modifier.testTag("sentence-emoji").semantics { contentDescription = tone ?: "" }.offset(x = -badge * 0.3f, y = -badge * 0.62f).scale(pop),
            fontSize = textSize * 0.95f,
        )
    }
}

/**
 * The live transcript as sentences, oldest on top, scrolled to the newest. The sentence still being spoken is pale italic text.
 * Older lines fade under the top edge when [fadeTop] is on.
 */
@Composable
fun ToneSentences(
    live: LiveTranscript,
    textSize: TextUnit,
    plain: Color,
    modifier: Modifier = Modifier,
    gap: Dp = 18.dp,
    fadeTop: Boolean = true,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(live.segments.size, live.partial) { scroll.animateScrollTo(scroll.maxValue) }
    val fade = Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        if (fadeTop) drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.22f to Color.Black, 1f to Color.Black), blendMode = BlendMode.DstIn)
    }
    Column(modifier.then(fade).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(gap)) {
        for (s in live.segments) ToneSentence(s.text, s.tone, textSize, plain)
        if (live.partial.isNotEmpty()) {
            Text(live.partial, Modifier.testTag("partial"), color = plain.copy(alpha = 0.55f), fontSize = textSize, lineHeight = textSize * 1.18f, fontStyle = FontStyle.Italic, fontWeight = FontWeight.Medium)
        }
    }
}

/** The tone blocks of a saved note (see [ToneSentence]), in spoken order, without scrolling of their own. */
@Composable
fun ToneRunList(runs: List<app.talkto.model.ToneRun>, textSize: TextUnit, plain: Color, modifier: Modifier = Modifier, gap: Dp = 16.dp) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (r in runs) ToneSentence(r.text, r.tone, textSize, plain)
    }
}
