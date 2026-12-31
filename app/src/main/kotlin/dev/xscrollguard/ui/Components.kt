package dev.xscrollguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/** A screen: an optional back arrow, a serif title and blocks that scroll. */
@Composable
internal fun Screen(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val focus = LocalFocusManager.current
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(LocalPalette.current.background))
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            // A tap beside a text field ends the typing, which applies what was typed.
            .clickable(interactionSource = null, indication = null) { focus.clearFocus() }
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(Modifier.heightIn(min = 60.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                // Pulled left so that the arrow, not its touch target, lines up with the text below.
                Box(
                    Modifier
                        .offset(x = (-14).dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .semantics { contentDescription = "Back" },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("‹", fontSize = 32.sp, color = LocalPalette.current.inkColor)
                }
            }
            Text(title, Modifier.offset(x = if (onBack != null) (-18).dp else 0.dp), style = Type.title, color = LocalPalette.current.inkColor)
        }
        content()
    }
}

/** A group of rows under a hairline, with an optional small caption. */
@Composable
internal fun Block(caption: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = LocalPalette.current.lineColor)
        Column(Modifier.padding(top = 10.dp)) {
            if (caption != null) Sub(caption, Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

@Composable
internal fun Body(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = Type.body, color = LocalPalette.current.inkColor)

@Composable
internal fun Sub(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.subColor) =
    Text(text, modifier, style = Type.small, color = color)

/** A title, an optional second line and something at the end; [onClick] adds a chevron. */
@Composable
internal fun ItemRow(
    title: String,
    sub: String? = null,
    modifier: Modifier = Modifier,
    subColor: Color = LocalPalette.current.subColor,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 52.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        if (leading != null) Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.strong, color = LocalPalette.current.inkColor)
            if (sub != null) Sub(sub, color = subColor)
        }
        trailing?.invoke()
        if (onClick != null) {
            Text("›", Modifier.padding(start = 10.dp), fontSize = 22.sp, color = LocalPalette.current.subColor)
        }
    }
}

@Composable
internal fun SwitchRow(title: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    val palette = LocalPalette.current
    ItemRow(
        title,
        sub,
        Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange),
        trailing = {
            Switch(
                checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = palette.accentColor,
                    checkedThumbColor = Color(palette.onAccent),
                    uncheckedTrackColor = palette.lineColor,
                    uncheckedThumbColor = Color(palette.surface),
                    uncheckedBorderColor = palette.lineColor,
                ),
            )
        },
    )
}

@Composable
internal fun ChoiceRow(title: String, selected: Boolean, sub: String? = null, onSelect: () -> Unit) {
    ItemRow(
        title,
        sub,
        Modifier.selectable(selected, role = Role.RadioButton, onClick = onSelect),
        leading = { RadioButton(selected, onClick = null) },
    )
}

@Composable
internal fun AccentButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick, modifier, shape = RoundedCornerShape(8.dp)) { Text(text) }
}

/**
 * A text field with no Save button: what was typed is applied on Done, when the field is left and when
 * the app is. Not at each key: typing "15" passes through "1", which would lower a limit at once.
 * [apply] returns why the text was refused, or null; the stored value then stays.
 */
@Composable
internal fun ApplyField(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    number: Boolean = true,
    placeholder: String? = null,
    /** Drawn as a large serif number followed by this unit, without a box. */
    unit: String? = null,
    apply: (String) -> String?,
) {
    var text by remember(value) { mutableStateOf(value) }
    var error by remember(value) { mutableStateOf<String?>(null) }
    val latestApply by rememberUpdatedState(apply)
    val latestValue by rememberUpdatedState(value)
    val focus = LocalFocusManager.current
    val commit = {
        if (text != latestValue) {
            error = latestApply(text)
            // A refused text is dropped so that the field shows the value still in force.
            if (error != null) text = latestValue
        }
    }
    val latestCommit by rememberUpdatedState(commit)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { latestCommit() }
    DisposableEffect(Unit) { onDispose { latestCommit() } }

    Column(modifier) {
        val watched = Modifier.onFocusChanged { if (!it.isFocused) latestCommit() }
        val keyboard = KeyboardOptions(
            keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
            imeAction = ImeAction.Done,
        )
        val done = KeyboardActions(onDone = { focus.clearFocus() })
        if (unit == null) {
            OutlinedTextField(
                text,
                onValueChange = { text = it },
                watched.fillMaxWidth(),
                label = { Text(label) },
                placeholder = placeholder?.let { { Text(it) } },
                singleLine = true,
                isError = error != null,
                keyboardOptions = keyboard,
                keyboardActions = done,
            )
        } else {
            val palette = LocalPalette.current
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                BasicTextField(
                    text,
                    onValueChange = { text = it },
                    watched
                        .alignByBaseline()
                        .width(IntrinsicSize.Min)
                        .semantics { contentDescription = label },
                    textStyle = Type.number.copy(color = palette.inkColor),
                    cursorBrush = SolidColor(palette.accentColor),
                    singleLine = true,
                    keyboardOptions = keyboard,
                    keyboardActions = done,
                )
                Text(unit, Modifier.alignByBaseline().padding(start = 8.dp), style = Type.body, color = palette.subColor)
            }
        }
        error?.let { Sub(it, Modifier.padding(top = 4.dp), color = LocalPalette.current.warnColor) }
    }
}

@Composable
internal fun Gap(height: Int) = Spacer(Modifier.height(height.dp))
