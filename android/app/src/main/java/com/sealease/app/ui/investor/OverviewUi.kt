package com.sealease.app.ui.investor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sealease.app.ui.account.OnboardingAccent
import com.sealease.app.ui.account.OnboardingBrand
import com.sealease.app.ui.account.OnboardingButton
import com.sealease.app.ui.account.OnboardingInk
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.toneColors

// What the investor's overview screens share: withdrawals, statements, referrals and orders.

/** The dark card at the top of a screen: one main figure, a line about it, then any tiles and buttons. */
@Composable
internal fun OverviewHeader(
    icon: ImageVector,
    label: String,
    value: String,
    note: String? = null,
    valueStyle: TextStyle = MaterialTheme.typography.headlineLarge,
    content: @Composable ColumnScope.() -> Unit = {},
) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
) {
    Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.08f),
        modifier = Modifier.align(Alignment.TopEnd).padding(top = 12.dp, end = 12.dp).size(96.dp))
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = OnboardingAccent)
            Text(value, style = valueStyle, fontWeight = FontWeight.Bold, color = Color.White)
            if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
        }
        content()
    }
}

/** A line in a [PlainCard]: an icon, a title and a note, with a figure or status at the end. */
@Composable
internal fun ListRow(
    icon: ImageVector,
    title: String,
    note: String? = null,
    onClick: (() -> Unit)? = null,
    end: @Composable ColumnScope.() -> Unit = {},
) = Row(
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconTile(icon, 40.dp)
    Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        if (!note.isNullOrBlank()) Hint(note)
    }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp), content = end)
    if (onClick != null) {
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp).size(16.dp))
    }
}

@Composable
internal fun RowAmount(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

@Composable
internal fun RowDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** Rows in one card, with a line between them. */
@Composable
internal fun <T> RowsCard(rows: List<T>, row: @Composable (T) -> Unit) = PlainCard {
    rows.forEachIndexed { i, it ->
        if (i > 0) RowDivider()
        row(it)
    }
}

@Composable
internal fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.padding(top = 4.dp).semantics { heading() })

/** Nothing here yet: what will appear, and optionally what to do about it. */
@Composable
internal fun EmptyCard(icon: ImageVector, title: String, text: String, action: @Composable ColumnScope.() -> Unit = {}) = PlainCard {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IconTile(icon, 52.dp)
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action()
    }
}

/** Something waiting for the investor: what it is, the amount it is about, why it matters, and the button that does it. */
@Composable
internal fun ActionCard(icon: ImageVector, title: String, about: String, amount: String, note: String, button: String, onClick: () -> Unit) = PlainCard {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val (background, foreground) = toneColors(Tone.WARNING)
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(background), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = foreground, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.semantics { heading() })
                Hint(about)
            }
            Text(amount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Hint(note)
        OnboardingButton(button, onClick = onClick)
    }
}
