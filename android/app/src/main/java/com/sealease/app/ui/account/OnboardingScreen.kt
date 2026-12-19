package com.sealease.app.ui.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.CurrentUser
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.RefreshOnResume
import com.sealease.app.ui.common.StatusChip
import com.sealease.app.ui.common.Tone
import com.sealease.app.ui.common.rememberLoader
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

class OnboardingActions(
    val email: () -> Unit,
    val personal: () -> Unit,
    val verification: () -> Unit,
    val bankAccounts: () -> Unit,
    val explore: () -> Unit,
)

internal enum class StepStatus { DONE, UNDER_REVIEW, NOT_APPROVED, UP_NEXT, LATER }

internal data class OnboardingStep(val key: String, val status: StepStatus)

/**
 * The four steps of account setup, in order, as the Account screen lists them. The first step not done is up next;
 * identity documents under review count as done (the review is ours), and rejected ones are to do again.
 */
internal fun onboardingSteps(emailVerified: Boolean, personalDone: Boolean, kycStatus: String?, bankAdded: Boolean): List<OnboardingStep> {
    val done = listOf(emailVerified, personalDone, kycStatus == "PENDING" || kycStatus == "APPROVED", bankAdded)
    val next = done.indexOfFirst { !it }
    return listOf("email", "personal", "identity", "bank").mapIndexed { i, key ->
        val status = when {
            key == "identity" && kycStatus == "PENDING" -> StepStatus.UNDER_REVIEW
            done[i] -> StepStatus.DONE
            key == "identity" && kycStatus == "REJECTED" -> StepStatus.NOT_APPROVED
            i == next -> StepStatus.UP_NEXT
            else -> StepStatus.LATER
        }
        OnboardingStep(key, status)
    }
}

private data class StepText(val title: String, val why: String, val action: String, val icon: ImageVector)

private val stepText = mapOf(
    "email" to StepText("Confirm your email", "So we can send you your agreements, receipts and alerts.", "Confirm email", Icons.Filled.Email),
    "personal" to StepText("Personal details", "Your phone, date of birth, nationality and address.", "Add details", Icons.Filled.Person),
    "identity" to StepText("Verify your identity", "Upload your identity documents. Our team reviews them.", "Verify identity", Icons.Filled.Badge),
    "bank" to StepText("Add a bank account", "The account your withdrawals are paid into.", "Add bank account", Icons.Filled.AccountBalance),
)

private val Ink = OnboardingInk
private val Brand = OnboardingBrand
private val Accent = OnboardingAccent
private val Success = OnboardingSuccess

private data class OnboardingView(val steps: List<OnboardingStep>)

/** Account setup as a guided path: progress, then each step with why it is needed and a way to do it. */
@Composable
fun OnboardingScreen(api: SeaLeaseApi, user: CurrentUser, snackbar: SnackbarHostState, open: OnboardingActions) {
    val loader = rememberLoader("onboarding") {
        coroutineScope {
            val profile = async { api.profile() }
            val banks = async { runCatching { api.bankAccounts().isNotEmpty() }.getOrDefault(false) }
            val p = profile.await()
            OnboardingView(onboardingSteps(user.emailVerified, p.missingPersonalDetails.isEmpty(), p.kycStatus, banks.await()))
        }
    }
    RefreshOnResume(loader)
    val actions = mapOf("email" to open.email, "personal" to open.personal, "identity" to open.verification, "bank" to open.bankAccounts)
    LoadedList(loader, snackbar) { view ->
        val done = view.steps.count { it.status == StepStatus.DONE || it.status == StepStatus.UNDER_REVIEW }
        item { Hero(done, view.steps.size, allDone = view.steps.all { it.status == StepStatus.DONE }, open.explore) }
        view.steps.forEachIndexed { i, step ->
            item(key = step.key) {
                StepRow(i + 1, step, last = i == view.steps.lastIndex, onClick = actions.getValue(step.key))
            }
        }
        item {
            Text(
                "We verify every investor before they can invest or withdraw. Your details are used to verify you and to pay you.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun Hero(done: Int, total: Int, allDone: Boolean, explore: () -> Unit) = Box(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(Ink, Brand))),
) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("YOUR ONBOARDING", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = Accent)
                Text(if (allDone) "You're all set" else "Let's get you ready to invest",
                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White,
                    modifier = Modifier.semantics { heading() })
                Text(
                    if (allDone) "Your account is ready. Choose a plan to start earning."
                    else "A few quick steps. Keep your identity documents and bank details handy.",
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f),
                )
            }
            Box(Modifier.padding(start = 16.dp).size(76.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { done.toFloat() / total },
                    modifier = Modifier.size(76.dp),
                    color = Accent,
                    trackColor = Color.White.copy(alpha = 0.15f),
                    strokeWidth = 7.dp,
                    strokeCap = StrokeCap.Round,
                )
                Text("$done/$total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
        }
        if (allDone) {
            Button(onClick = explore, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Ink)) {
                Text("Explore plans", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** One step on the path: its marker on the line, then a card with what it is, why, its status and its action. */
@Composable
private fun StepRow(number: Int, step: OnboardingStep, last: Boolean, onClick: () -> Unit) {
    val text = stepText.getValue(step.key)
    val active = step.status == StepStatus.UP_NEXT || step.status == StepStatus.NOT_APPROVED
    val finished = step.status == StepStatus.DONE || step.status == StepStatus.UNDER_REVIEW
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(36.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            val (fill, content) = when {
                finished -> Success to Color.White
                active -> Brand to Color.White
                else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Box(Modifier.size(32.dp).clip(CircleShape).background(fill), contentAlignment = Alignment.Center) {
                if (finished) Icon(Icons.Filled.Check, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                else Text("$number", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = content)
            }
            if (!last) {
                Box(Modifier.padding(vertical = 4.dp).width(2.dp).weight(1f)
                    .background(if (finished) Success.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant))
            }
        }
        Card(
            onClick = onClick,
            modifier = Modifier.weight(1f).padding(start = 12.dp, bottom = if (last) 0.dp else 12.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(if (active) 2.dp else 1.dp, if (active) Brand else MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = if (active) 4.dp else 0.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(text.icon, contentDescription = null, tint = if (active) Brand else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp))
                    Text(text.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f).padding(start = 10.dp))
                    when (step.status) {
                        StepStatus.DONE -> StatusChip("Done", Tone.SUCCESS)
                        StepStatus.UNDER_REVIEW -> StatusChip("Under review", Tone.WARNING)
                        StepStatus.NOT_APPROVED -> StatusChip("Not approved", Tone.DANGER)
                        StepStatus.UP_NEXT -> StatusChip("Up next", Tone.NEUTRAL)
                        StepStatus.LATER -> Unit
                    }
                }
                Text(
                    if (step.status == StepStatus.NOT_APPROVED) "Your documents were not approved. Please upload them again." else text.why,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (active) {
                    Button(onClick = onClick, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand, contentColor = Color.White)) {
                        Text(if (step.status == StepStatus.NOT_APPROVED) "Upload again" else text.action, fontWeight = FontWeight.SemiBold)
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, Modifier.padding(start = 8.dp).size(18.dp))
                    }
                }
            }
        }
    }
}
