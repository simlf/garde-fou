package dev.xscrollguard.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.xscrollguard.detect.RedditExceptions
import dev.xscrollguard.detect.subredditName

@Composable
internal fun RedditScreen(state: UiState, back: () -> Unit) {
    val context = LocalContext.current
    val reddit = state.settings.nsfw.reddit
    val change = { next: (RedditExceptions) -> RedditExceptions ->
        Changes.nsfw(context) { it.copy(reddit = next(it.reddit)) }
    }

    Screen("Reddit's NSFW label", back) {
        Block("Allowed subreddits") {
            if (reddit.allowed.isEmpty()) Sub("None yet.", Modifier.padding(bottom = 8.dp))
            reddit.allowed.sorted().forEach { name ->
                ItemRow("r/$name", trailing = {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { change { it.copy(allowed = it.allowed - name) } }
                            .semantics { contentDescription = "Remove r/$name" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("×", fontSize = 24.sp, color = LocalPalette.current.subColor)
                    }
                })
            }
            AddSubreddit(reddit.allowed) { name -> change { it.copy(allowed = it.allowed + name) } }
            Sub(
                "A tagged post from these never closes Reddit. The picture check still runs there.",
                Modifier.padding(top = 8.dp),
            )
        }
        Block {
            SwitchRow(
                "Let text posts through",
                reddit.textPostsPass,
                "A tagged post closes Reddit only when it shows a picture, video or gif.",
            ) { on -> change { it.copy(textPostsPass = on) } }
            ItemRow("Mature community notice", "Does not close Reddit. The posts behind it are still judged.")
        }
    }
}

@Composable
private fun AddSubreddit(allowed: Set<String>, add: (String) -> Unit) {
    var written by rememberSaveable { mutableStateOf("") }
    var refused by rememberSaveable { mutableStateOf<String?>(null) }
    val submit = {
        refused = subredditRefusal(written, allowed)
        if (refused == null) {
            subredditName(written)?.let(add)
            written = ""
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            written,
            onValueChange = {
                written = it
                refused = null
            },
            Modifier.weight(1f),
            label = { Text("Subreddit to allow") },
            placeholder = { Text("r/subreddit") },
            singleLine = true,
            isError = refused != null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
        AccentButton("Add", onClick = submit)
    }
    refused?.let { Sub(it, color = LocalPalette.current.warnColor) }
}
