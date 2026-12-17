package com.sealease.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sealease.app.ui.theme.Light
import kotlinx.coroutines.launch

/** A coloured note, like the web app's Notice. */
@Composable
fun Notice(tone: Tone, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val (background, foreground) = toneColors(tone)
    Surface(color = background, contentColor = foreground, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        // Coloured notices stay light in dark mode, so their buttons and links need the light colours to be readable.
        MaterialTheme(if (tone == Tone.NEUTRAL) MaterialTheme.colorScheme else Light) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}

@Composable
fun Notice(tone: Tone, text: String, modifier: Modifier = Modifier) = Notice(tone, modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun toneColors(tone: Tone): Pair<Color, Color> = when (tone) {
    Tone.SUCCESS -> Color(0xFFDDF4E4) to Color(0xFF14653A)
    Tone.WARNING -> Color(0xFFFDF0D5) to Color(0xFF7A4F00)
    Tone.DANGER -> Color(0xFFFBE0DE) to Color(0xFFA1261C)
    Tone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

/**
 * A detail the investor types into their bank's app (account number, IFSC, UPI ID, reference): shown large, with a
 * button that copies it.
 */
@Composable
fun CopyField(label: String, value: String?, mono: Boolean = true) {
    if (value.isNullOrBlank()) return
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                fontFamily = if (mono) FontFamily.Monospace else null)
        }
        IconButton(onClick = {
            scope.launch { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText(label, value))) }
        }) {
            Icon(Icons.Filled.ContentCopy, "Copy $label")
        }
    }
}

/** A text field with the backend's or the form's error under it. */
@Composable
fun FormField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    error: String? = null,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    enabled: Boolean = true,
    supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        modifier = modifier.fillMaxWidth(),
    )
}

data class Step(val label: String, val done: Boolean, val current: Boolean = false)

/** Where something is along its steps: done ones ticked, the current one highlighted. */
@Composable
fun Steps(steps: List<Step>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        steps.forEachIndexed { index, step ->
            val state = if (step.done) ", done" else if (step.current) ", current step" else ""
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clearAndSetSemantics { contentDescription = step.label + state },
            ) {
                val (background, foreground) = when {
                    step.done -> Color(0xFF1E9E5A) to Color.White
                    step.current -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(color = background, contentColor = foreground, shape = CircleShape, modifier = Modifier.size(24.dp)) {
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        if (step.done) Icon(Icons.Filled.Check, null, Modifier.size(16.dp))
                        else Text("${index + 1}", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(step.label, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (step.done || step.current) FontWeight.Medium else FontWeight.Normal,
                    color = if (step.done || step.current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Small grey text under a section, like the web app's hints. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}
