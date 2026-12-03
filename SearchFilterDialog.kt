package com.tensei.ytxtube

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Number of active search filters, for the badge on the Filter button. */
fun YouTube.SearchFilters.activeCount(): Int {
    var n = 0
    if (type != 0) n++
    if (duration != 0) n++
    if (date != 0) n++
    if (sort != 0) n++
    n += Integer.bitCount(features)
    if (hideShorts) n++
    if (minMinutes != 0) n++
    return n
}

@Composable
private fun FilterOption(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) c.primary else c.surfaceContainerHigh)
            .pressable(pressedScale = 0.96f) { onClick() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) c.onPrimary else c.onSurface,
        )
    }
}

@Composable
private fun FilterGroup(title: String, content: @Composable () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        Text(title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = c.onSurfaceVariant, letterSpacing = 0.8.sp)
        Spacer(Modifier.padding(top = 8.dp))
        content()
    }
}

/** YouTube-style filter popup: grouped options, Apply and Cancel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchFilterDialog(
    initial: YouTube.SearchFilters,
    onApply: (YouTube.SearchFilters) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val F = YouTube.SearchFilters
    var f by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(c.surfaceContainerLow)
                .padding(20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Search filters", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (!f.isDefault) {
                    Box(
                        Modifier.clip(CircleShape).pressable { f = YouTube.SearchFilters() }.padding(horizontal = 12.dp, vertical = 6.dp),
                    ) { Text("Reset", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.primary) }
                }
            }
            Column(Modifier.weight(1f, fill = false).heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                FilterGroup("Type") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        F.TYPES.forEachIndexed { i, l -> FilterOption(l, f.type == i) { f = f.copy(type = i) } }
                    }
                }
                FilterGroup("Duration") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        F.DURATIONS.forEachIndexed { i, l -> FilterOption(l, f.duration == i) { f = f.copy(duration = i) } }
                    }
                }
                FilterGroup("Upload date") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        F.DATES.forEachIndexed { i, l -> FilterOption(l, f.date == i) { f = f.copy(date = i) } }
                    }
                }
                FilterGroup("Sort by") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        F.SORTS.forEachIndexed { i, l -> FilterOption(l, f.sort == i) { f = f.copy(sort = i) } }
                    }
                }
                FilterGroup("Features") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        F.FEATURES.forEachIndexed { i, (l, _) ->
                            FilterOption(l, f.features and (1 shl i) != 0) { f = f.copy(features = f.features xor (1 shl i)) }
                        }
                    }
                }
                FilterGroup("In the app") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterOption("Hide Shorts", f.hideShorts) { f = f.copy(hideShorts = !f.hideShorts) }
                        F.MIN_MINUTES.forEach { m ->
                            FilterOption(if (m == 0) "Any min length" else "Min $m min", f.minMinutes == m) { f = f.copy(minMinutes = m) }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(CircleShape).pressable { onDismiss() }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                    Text("Cancel", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.onSurfaceVariant)
                }
                Spacer(Modifier.padding(start = 8.dp))
                Box(Modifier.clip(CircleShape).background(c.primary).pressable { onApply(f) }.padding(horizontal = 22.dp, vertical = 10.dp)) {
                    Text("Apply", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = c.onPrimary)
                }
            }
        }
    }
}
