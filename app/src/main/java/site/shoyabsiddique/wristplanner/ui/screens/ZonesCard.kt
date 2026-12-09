package site.shoyabsiddique.wristplanner.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.health.Metrics
import site.shoyabsiddique.wristplanner.health.Zone
import site.shoyabsiddique.wristplanner.ui.AppCard
import site.shoyabsiddique.wristplanner.ui.BigNumber
import site.shoyabsiddique.wristplanner.ui.theme.Fit

/** Resting heart rate over the last 7 days and how today's readings split across the zones. */
@Composable
fun ZonesCard(revision: Int, onGoals: () -> Unit, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis()
    val max = remember(revision) { Store.maxHeartRate }
    val week = remember(revision) { Store.samples(Metric.HeartRate, now - 7 * 86_400_000L) }
    val today = remember(revision) { week.filter { it.at >= java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() } }
    val resting = remember(week) { Metrics.restingHeart(week) }
    val shares = remember(today, max) { Metrics.zoneShares(today, max) }
    val current = today.lastOrNull()?.let { Zone.of(it.value, max) }
    AppCard(modifier = modifier, padding = 18) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Resting heart rate", style = MaterialTheme.typography.labelLarge)
                Text("Last 7 days", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
                BigNumber(resting?.toString() ?: "–", "bpm", Fit.Red, size = 34)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Now", style = MaterialTheme.typography.labelLarge)
                Text(current?.label ?: "No reading", style = MaterialTheme.typography.titleMedium, color = current?.let(::zoneColor) ?: Fit.Label)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("Today by zone", style = MaterialTheme.typography.labelMedium, color = Fit.Label)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)).background(Fit.Raised), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            shares.forEachIndexed { i, share ->
                if (share > 0f) Box(Modifier.weight(share).height(12.dp).background(zoneColor(Zone.entries[i])))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Zone.entries.forEachIndexed { i, zone ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(zoneColor(zone), CircleShape))
                    Text(" ${zone.label} ${Math.round(shares[i] * 100)}%", style = MaterialTheme.typography.labelSmall, color = Fit.Label)
                }
            }
        }
        Text("Maximum $max bpm. Change it in Goals.", style = MaterialTheme.typography.labelMedium, color = Fit.Label, modifier = Modifier.padding(top = 10.dp).let { it })
    }
}
