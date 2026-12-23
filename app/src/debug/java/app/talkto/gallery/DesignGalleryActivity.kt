package app.talkto.gallery

import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.talkto.design.Accent
import app.talkto.design.NoteColorTokens
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeMode
import app.talkto.design.ThemeSettings
import app.talkto.design.isDark
import app.talkto.model.NoteColors

/**
 * Debug-only. Shows every theme choice (mode, dynamic colour, AMOLED, six accents), the 12 note colours, the type scale and the
 * Material components the app uses, with live switches. Intent extras preset the choices so screenshots can be scripted.
 */
class DesignGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val initial = ThemeSettings(
            mode = when (intent.getStringExtra("mode")) { "light" -> ThemeMode.Light; "dark" -> ThemeMode.Dark; else -> ThemeMode.System },
            dynamicColor = intent.getBooleanExtra("dynamic", true),
            amoled = intent.getBooleanExtra("amoled", false),
            accent = Accent.of(intent.getStringExtra("accent")),
            theme = app.talkto.design.AppTheme.entries.firstOrNull { it.id == intent.getStringExtra("theme") } ?: app.talkto.design.AppTheme.Session,
        )
        val section = intent.getStringExtra("section") ?: "all"
        setContent {
            var settings by rememberSaveable(stateSaver = SettingsSaver) { mutableStateOf(initial) }
            TalktoTheme(settings) {
                when (section) {
                    "orbs" -> OrbDemo(intent.getStringExtra("orb"), intent.getStringExtra("palette"), intent.getStringExtra("tone"), intent.getFloatExtra("level", -1f))
                    "waves" -> WavesDemo(intent.getStringExtra("tone"))
                    "home" -> HomeGallery(intent.getIntExtra("notes", 40))
                    "meeting", "meetings" -> MeetingGallery(section == "meetings")
                    else -> Gallery(settings, { settings = it }, section)
                }
            }
        }
    }
}

private val SettingsSaver = androidx.compose.runtime.saveable.listSaver<ThemeSettings, Any>(
    save = { listOf(it.mode.name, it.dynamicColor, it.amoled, it.accent.id) },
    restore = { ThemeSettings(ThemeMode.valueOf(it[0] as String), it[1] as Boolean, it[2] as Boolean, Accent.of(it[3] as String)) },
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Gallery(settings: ThemeSettings, onChange: (ThemeSettings) -> Unit, section: String) {
    val dark = isDark(settings.mode, isSystemInDarkTheme())
    Scaffold(
        topBar = { TopAppBar(title = { Text("Design gallery") }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = {}, icon = { Icon(Lucide.Plus, null) }, text = { Text("New note") }) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (section == "all" || section == "controls") item { Controls(settings, onChange) }
            if (section == "all" || section == "notes") item {
                Heading("Note colours (${if (dark) "dark" else "light"})")
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    NoteColors.names.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { name -> NoteCard(name, dark, Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (section == "all" || section == "tone") item {
                Heading("How it sounded")
                val c = NoteColorTokens.of("Default", dark)
                Surface(color = c.fill, shape = MaterialTheme.shapes.medium, modifier = Modifier.padding(top = 8.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)) {
                    app.talkto.design.ToneText(
                        app.talkto.model.AnnotatedTranscript.parse("[Sad][Whispering]I'm ((sorry)) about that, really (truly)[/Whispering][/Sad] [Sigh] okay [Pause_long] then [Excitement]this is great news[/Excitement] [Pause_medium] [Calm]see you soon[/Calm] [Accent='british-english']"),
                        c.text, c.secondary, Modifier.padding(16.dp),
                    )
                }
            }
            if (section == "all" || section == "type") item { TypeScale() }
            if (section == "all" || section == "components") item { Components() }
        }
    }
}

@Composable private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(settings: ThemeSettings, onChange: (ThemeSettings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Theme")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = settings.mode == m, onClick = { onChange(settings.copy(mode = m)) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                ) { Text(m.name) }
            }
        }
        val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dynamic colour" + if (dynamicAvailable) "" else " (needs Android 12)", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(settings.dynamicColor && dynamicAvailable, { onChange(settings.copy(dynamicColor = it)) }, enabled = dynamicAvailable)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("AMOLED black", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(settings.amoled, { onChange(settings.copy(amoled = it)) })
        }
        Text("Accent (used when dynamic colour is off)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Accent.entries.forEach { a ->
                FilterChip(
                    selected = settings.accent == a, onClick = { onChange(settings.copy(accent = a)) }, label = { Text(a.label) },
                    leadingIcon = { Box(Modifier.size(12.dp).clip(CircleShape).background(a.seed)) },
                )
            }
        }
    }
}

@Composable
private fun NoteCard(name: String, dark: Boolean, modifier: Modifier) {
    val c = NoteColorTokens.of(name, dark)
    Surface(
        modifier = modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
        shape = MaterialTheme.shapes.medium, color = c.fill,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = c.text)
            Text("Send the quarterly report to Sarah", style = MaterialTheme.typography.bodySmall, color = c.text)
            Text("2 min ago", style = MaterialTheme.typography.labelSmall, color = c.secondary)
        }
    }
}

@Composable
private fun TypeScale() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Heading("Type (Roboto Flex)")
        val t = MaterialTheme.typography
        listOf(
            "Display small" to t.displaySmall, "Headline medium" to t.headlineMedium, "Title large" to t.titleLarge,
            "Title medium" to t.titleMedium, "Body large: a note's text reads like this" to t.bodyLarge,
            "Body medium: card text and list items" to t.bodyMedium, "Label large: buttons" to t.labelLarge, "Label small: 2 min ago" to t.labelSmall,
        ).forEach { (text, style) -> Text(text, style = style) }
        Text("Numerals 0123456789 · ñandú · Ünïcode", style = t.bodyLarge)
    }
}

@Composable
private fun Components() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Components")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({}) { Text("Filled") }
            FilledTonalButton({}) { Text("Tonal") }
            OutlinedButton({}) { Text("Outlined") }
            TextButton({}) { Text("Text") }
        }
        OutlinedTextField(value = "Search notes", onValueChange = {}, modifier = Modifier.fillMaxWidth(), label = { Text("Search") })
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Elevated card", style = MaterialTheme.typography.titleMedium)
                Text("Tonal elevation, no arbitrary shadows.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
