package com.sealease.app.ui.investor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sealease.app.data.PlatformStats
import com.sealease.app.data.SeaLeaseApi
import com.sealease.app.ui.common.Hint
import com.sealease.app.ui.common.LoadedList
import com.sealease.app.ui.common.SectionCard
import com.sealease.app.ui.common.rememberLoader
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

/**
 * The company behind SeaLease, as the website's About section (frontend/src/features/landing/overview.tsx) tells it.
 * Keep the two in step: the facts and the track record's baseline are the same.
 */
internal object Company {
    const val NAME = "Leasefleet Solutions Private Limited"
    const val CIN = "U52240PN2026PTC261727"
    const val REGISTERED_OFFICE = "Humgaon, Jawali, Satara 415514, Maharashtra, India"
    const val FOUNDED = 2022
    const val INCORPORATED = 2026
    const val CONTAINERS_OWNED = 1000
    val founders = listOf("Sangramsinh Shinde" to "Managing Director", "Noel David" to "Director")
    const val MAP_URL = "https://www.google.com/maps/search/?api=1&query=17.859974651202982,73.86647178067095"
    const val MCA_URL = "https://www.mca.gov.in"
    const val MISSION =
        "To build the container capacity that trade depends on, and to let everyday investors own a share of it and earn from it."
}

/** The business before the platform: 2,000 investors with ₹60,000 each on average, ₹12 Cr in all. */
private const val BASELINE_INVESTORS = 2000L
private val BASELINE_INVESTED: BigDecimal = BigDecimal(BASELINE_INVESTORS * 60_000)

/** Returns on that capital at 30% a year. It built up steadily from 2022 to the platform's launch, and earns in full since. */
private val RETURNS_FROM: Instant = LocalDate.of(2022, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC)
private val BUILT_UP_UNTIL: Instant = LocalDate.of(2026, 12, 19).atStartOfDay().toInstant(ZoneOffset.UTC)
private const val YEAR_MS = 365.25 * 24 * 60 * 60 * 1000

/** Years of the full capital's earning up to [now]: the build-up counts half, as the capital grew along it. */
internal fun earningYears(now: Instant): Double {
    val from = RETURNS_FROM.toEpochMilli().toDouble()
    val end = BUILT_UP_UNTIL.toEpochMilli().toDouble()
    val t = now.toEpochMilli().toDouble()
    if (t <= from) return 0.0
    val ramp = (end - from) / YEAR_MS
    if (t <= end) return Math.pow((t - from) / YEAR_MS, 2.0) / (2 * ramp)
    return ramp / 2 + (t - end) / YEAR_MS
}

internal data class Figure(val value: String, val label: String)

/** The track record: the baseline plus what the platform's books add, as on the website. */
internal fun trackRecord(stats: PlatformStats?, now: Instant): List<Figure> {
    val invested = BASELINE_INVESTED + (stats?.invested?.amount?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
    val credited = BASELINE_INVESTED.multiply(BigDecimal.valueOf(0.30 * earningYears(now))) +
        (stats?.paidToInvestors?.amount?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
    return listOf(
        Figure(compactRupees(invested), "Investments made"),
        Figure(compactRupees(credited), "Returns credited to investors"),
        Figure(roundedCount(BASELINE_INVESTORS + (stats?.investors ?: 0)), "Investors"),
        Figure(roundedCount(Company.CONTAINERS_OWNED.toLong()), "Containers owned"),
    )
}

private val CRORE = BigDecimal(10_000_000)
private val LAKH = BigDecimal(100_000)
private val indian: NumberFormat get() = NumberFormat.getIntegerInstance(Locale.forLanguageTag("en-IN"))

/** "₹12.4 Cr+", "₹8.5 L+" or the whole rupees below a lakh. Rounded down, so the "+" stays true. */
internal fun compactRupees(rupees: BigDecimal): String {
    fun tenths(unit: BigDecimal): String {
        val n = rupees.multiply(BigDecimal.TEN).divide(unit, 0, RoundingMode.FLOOR).toLong()
        return if (n % 10 == 0L) indian.format(n / 10) else "${n / 10}.${n % 10}"
    }
    return when {
        rupees >= CRORE -> "₹${tenths(CRORE)} Cr+"
        rupees >= LAKH -> "₹${tenths(LAKH)} L+"
        else -> "₹${indian.format(rupees.setScale(0, RoundingMode.FLOOR).toLong())}+"
    }
}

/** A count in full, rounded down to the hundred once past a thousand: 2,007 → "2,000+". */
internal fun roundedCount(count: Long): String = "${indian.format(if (count < 1000) count else count / 100 * 100)}+"

private val values = listOf(
    Triple(Icons.Filled.ReceiptLong, "Everything on record",
        "Every investment comes with an agreement, and every return credited to you is in our ledger and your account."),
    Triple(Icons.Filled.Inventory2, "Real assets, real income",
        "Returns come from containers that businesses lease to move their goods: income from work that trade needs done."),
    Triple(Icons.Filled.TrendingUp, "Steady growth",
        "We started with one container and grew to more than 1,000, adding to the fleet one lease at a time."),
)

/** Who runs SeaLease: the story, the track record, the mission and the company's registration. As the website's About. */
@Composable
fun AboutScreen(api: SeaLeaseApi, snackbar: SnackbarHostState) {
    // The figures still show, without the platform's part, when the stats cannot be read.
    val loader = rememberLoader("about") { runCatching { api.platformStats() }.getOrNull() }
    val uri = LocalUriHandler.current
    LoadedList(loader, snackbar) { stats ->
        item {
            SectionCard {
                Text("A leasing business you can invest in", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Body("SeaLease was founded in ${Company.FOUNDED} by ${Company.founders.joinToString(" and ") { it.first }}, " +
                    "to improve the transportation and import–export infrastructure that trade runs on. It started with a single " +
                    "shipping container. Today the company owns more than ${roundedCount(Company.CONTAINERS_OWNED.toLong()).dropLast(1)} containers.")
                Body("Businesses lease those containers from us to move their goods, and the lease income is what pays our " +
                    "investors their returns, every month.")
                Body("The business is run by ${Company.NAME}, incorporated in ${Company.INCORPORATED} as a private limited company " +
                    "with the Ministry of Corporate Affairs, Government of India, under the Companies Act, 2013. Its registered " +
                    "office is in Satara, Maharashtra.")
            }
        }
        item {
            SectionCard("Since ${Company.FOUNDED}") {
                Hint("Investors have been receiving returns from SeaLease since ${Company.FOUNDED}. The figures cover our business since then.")
                trackRecord(stats, Instant.now()).chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { figure -> FigureTile(figure, Modifier.weight(1f)) }
                    }
                }
                Hint("Past returns are not a guarantee of future returns.", Modifier.padding(top = 6.dp))
            }
        }
        item {
            SectionCard("Our mission") {
                Text(Company.MISSION, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                values.forEach { (icon, title, body) -> Value(icon, title, body) }
            }
        }
        item {
            SectionCard("Company details") {
                Detail("Company", Company.NAME)
                Detail("Founded", Company.FOUNDED.toString())
                Detail("Incorporated", Company.INCORPORATED.toString())
                Detail("Fleet", "${roundedCount(Company.CONTAINERS_OWNED.toLong())} containers owned")
                Detail("Corporate Identity Number", Company.CIN)
                Detail("Registered office", Company.REGISTERED_OFFICE)
                TextButton(onClick = { uri.openUri(Company.MAP_URL) }) {
                    Icon(Icons.Filled.Place, contentDescription = null, Modifier.size(18.dp))
                    Text("View on Google Maps", Modifier.padding(start = 6.dp))
                }
                HorizontalDivider()
                Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Label("Founders")
                    Company.founders.forEach { (name, role) ->
                        Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Hint(role)
                    }
                }
                HorizontalDivider()
                Hint("You can check our registration on the Ministry of Corporate Affairs website with the CIN above.")
                TextButton(onClick = { uri.openUri(Company.MCA_URL) }) {
                    Text("Open mca.gov.in")
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, Modifier.padding(start = 6.dp).size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A label with its value below it: for values too long for one line beside the label. */
@Composable
private fun Detail(label: String, value: String) = Column(Modifier.padding(vertical = 2.dp)) {
    Label(label)
    Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
}

@Composable
private fun FigureTile(figure: Figure, modifier: Modifier) = OutlinedCard(modifier) {
    Column(Modifier.padding(12.dp)) {
        Text(figure.value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        Hint(figure.label)
    }
}

@Composable
private fun Value(icon: ImageVector, title: String, body: String) = Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Top) {
    Icon(icon, contentDescription = null, Modifier.padding(top = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
    Column(Modifier.padding(start = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Hint(body)
    }
}
