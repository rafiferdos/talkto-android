package app.talkto.design

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.X

/**
 * The one search field of the app: Material's search input in its filled pill. The caller keeps [text] in a state of its own (never read back from a flow: it comes late and
 * the cursor jumps). [found] is how many were found, with the words TalkBack says for it. [leading] stands in for the magnifier. [focused] opens the keyboard at once.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchField(
    text: String, onText: (String) -> Unit, hint: String, clear: String, tag: String, modifier: Modifier = Modifier,
    found: Pair<Int, String>? = null, focused: Boolean = false, onFocus: () -> Unit = {}, leading: (@Composable () -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }; val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (focused) focus.requestFocus() }
    Surface(modifier.heightIn(min = SearchBarDefaults.InputFieldHeight), SearchBarDefaults.inputFieldShape, scheme.surfaceContainerHigh) {
        SearchBarDefaults.InputField(
            query = text, onQueryChange = onText, onSearch = { keyboard?.hide() }, expanded = false, onExpandedChange = { if (it) onFocus() },
            modifier = Modifier.focusRequester(focus).testTag(tag),
            placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = leading ?: { Icon(Lucide.Search, null, Modifier.size(22.dp)) },
            trailingIcon = if (text.isEmpty() && found == null) null else ({
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (found != null) Text("${found.first}", Modifier.padding(start = 4.dp, end = if (text.isEmpty()) 20.dp else 0.dp).testTag("$tag-count").semantics { contentDescription = found.second; liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelLarge)
                    if (text.isNotEmpty()) IconButton({ onText("") }) { Icon(Lucide.X, clear, Modifier.size(22.dp)) }
                }
            }),
        )
    }
}
