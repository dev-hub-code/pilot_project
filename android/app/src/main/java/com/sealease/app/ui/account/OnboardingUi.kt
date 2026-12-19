package com.sealease.app.ui.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material.icons.automirrored.filled.ArrowForward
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** The onboarding screens' colours: the brand's ink and blue, with a light blue accent on them. */
internal val OnboardingInk = Color(0xFF0F1F38)
internal val OnboardingBrand = Color(0xFF1F62C9)
internal val OnboardingAccent = Color(0xFF8FC0FA)
internal val OnboardingSuccess = Color(0xFF1E9E5A)

/** Where a setup screen sits in onboarding: "Step 2 of 4", a bar per step, then the screen's title and why. */
@Composable
internal fun OnboardingHeader(step: Int?, title: String, subtitle: String, total: Int = 4) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(OnboardingInk, OnboardingBrand))),
) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (step != null) {
            Text("STEP $step OF $total", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = OnboardingAccent)
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp).semantics { contentDescription = "Step $step of $total" },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(total) { i ->
                    Box(Modifier.weight(1f).height(6.dp).clip(CircleShape)
                        .background(if (i < step) OnboardingAccent else Color.White.copy(alpha = 0.18f)))
                }
            }
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White,
            modifier = Modifier.semantics { heading() })
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f))
    }
}

/** A part of a form: an icon tile and title, an optional line under it, then its fields. */
@Composable
internal fun FormSection(icon: ImageVector, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(OnboardingBrand.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = OnboardingBrand, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        content()
    }
}

/** The account holder: their initials in a circle, their name and email. */
@Composable
internal fun HolderBadge(name: String, email: String) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)).padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
    Box(Modifier.size(44.dp).clip(CircleShape).background(OnboardingBrand), contentAlignment = Alignment.Center) {
        Text(initials.ifEmpty { "?" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
    Column(Modifier.padding(start = 12.dp)) {
        Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A short note with an icon, for what the investor should know before saving. */
@Composable
internal fun InfoLine(icon: ImageVector, text: String) = Row(verticalAlignment = Alignment.Top) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp).size(16.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
}

/** The main action on an onboarding screen: full width, in the brand's blue, with an arrow. */
@Composable
internal fun OnboardingButton(text: String, enabled: Boolean = true, onClick: () -> Unit) = androidx.compose.material3.Button(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.fillMaxWidth().height(52.dp),
    shape = RoundedCornerShape(14.dp),
    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = OnboardingBrand, contentColor = Color.White),
) {
    Text(text, fontWeight = FontWeight.SemiBold)
    Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
        Modifier.padding(start = 8.dp).size(18.dp))
}
