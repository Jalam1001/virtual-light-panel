package io.github.jalam1001.vlp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.jalam1001.vlp.device.Availability
import io.github.jalam1001.vlp.ui.theme.Accent
import io.github.jalam1001.vlp.ui.theme.Line
import io.github.jalam1001.vlp.ui.theme.Muted
import io.github.jalam1001.vlp.ui.theme.Ok
import io.github.jalam1001.vlp.ui.theme.Panel
import io.github.jalam1001.vlp.ui.theme.Warn

@Composable
fun VCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(16.dp))
            .border(1.dp, Line, RoundedCornerShape(16.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Muted, modifier = modifier)
}

@Composable
fun Note(text: String, color: Color = Accent, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            .semantics(mergeDescendants = true) {}
            .padding(14.dp),
    ) { Text(text, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun ValueRow(label: String, value: String, modifier: Modifier = Modifier, valueTag: String? = null) {
    // The label keeps its own width; a long value wraps under itself, right-aligned.
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 16.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"),
            color = Accent,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f).let { if (valueTag != null) it.testTag(valueTag) else it },
        )
    }
}

@Composable
fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    tag: String,
    steps: Int = 0,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
) {
    Column {
        ValueRow(label, display, valueTag = "$tag-value")
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.testTag(tag),
        )
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

@Composable
fun LockedRow(label: String) {
    ValueRow(label, "held at 0")
}

@Composable
fun Dot(color: Color, size: Int = 18) {
    Box(Modifier.size(size.dp).background(color, CircleShape).border(1.dp, Color(0x33FFFFFF), CircleShape))
}

@Composable
fun AvailabilityBadge(a: Availability) {
    val (text, c) = when (a) {
        Availability.AVAILABLE -> "Available" to Ok
        Availability.UNAVAILABLE -> "Unavailable" to Warn
        Availability.UNSUPPORTED -> "Not supported" to Muted
    }
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = c,
        modifier = Modifier.border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

fun packedColor(p: Int): Color = Color(0xFF000000.toInt() or (p and 0xFFFFFF))

fun pct(v: Double): String = "${Math.round(v * 100)} %"
