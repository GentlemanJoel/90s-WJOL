package com.joel.wjol

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Setup card for the CD changer (v2.12.0), shown only while the SONARA
// faceplate is selected: which album is in each of the six discs, and the
// scratched-disc effect. Albums are the subfolders of <song folder>/CDs.
// ---------------------------------------------------------------------------
@Composable
fun CdChangerCard(engine: RadioEngine, text: Color, accent: Color, muted: Color, startOpen: Boolean = false) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(startOpen) }
    var albums by remember { mutableStateOf<List<String>?>(null) }
    var rescan by remember { mutableStateOf(0) }
    val treeUri = engine.treeUri

    var dmg by remember { mutableStateOf(RadioEffects.cdDamageEnabled) }
    var minCov by remember { mutableStateOf(RadioEffects.cdDamageMinCoveragePct.toFloat()) }
    var maxCov by remember { mutableStateOf(RadioEffects.cdDamageMaxCoveragePct.toFloat()) }
    var minDur by remember { mutableStateOf(RadioEffects.cdDamageMinDurationSec) }
    var maxDur by remember { mutableStateOf(RadioEffects.cdDamageMaxDurationSec) }
    var sev by remember { mutableStateOf(RadioEffects.cdDamageSeverity) }

    LaunchedEffect(treeUri, rescan, expanded) {
        if (!expanded || treeUri == null) return@LaunchedEffect
        albums = withContext(Dispatchers.IO) {
            if (rescan > 0) CdCache.clear()
            CdCache.albums(context, treeUri)
        }
    }

    SubCard(
        title = "CD Changer", text = text, accent = accent,
        expanded = expanded, onExpandToggle = { expanded = !expanded }
    ) {
        if (!expanded) return@SubCard
        Text(
            "Albums come from the CDs folder inside your song folder (one subfolder per album).",
            color = muted, fontSize = 11.sp
        )
        Spacer(Modifier.height(6.dp))
        val list = albums
        when {
            treeUri == null -> Text("Pick your song folder first.", color = muted, fontSize = 12.sp)
            list == null -> Text("Looking for albums...", color = muted, fontSize = 12.sp)
            list.isEmpty() -> Text("No albums found. Add folders under CDs/ and rescan.", color = muted, fontSize = 12.sp)
        }
        for (slot in 0 until CD_SLOTS) {
            DiscRow(
                slot = slot,
                current = engine.cdAlbums[slot],
                albums = list ?: emptyList(),
                onPick = { engine.setCdAlbum(slot, it) },
                text = text, accent = accent
            )
        }
        Spacer(Modifier.height(2.dp))
        SetupChip("Rescan CDs folder", false) { Sfx.click(context); rescan++ }

        Spacer(Modifier.height(4.dp))
        SubCard(
            title = "Scratched disc", text = text, accent = accent,
            checked = dmg,
            onCheckedChange = { v -> dmg = v; RadioEffects.setCdDamage(context, v) }
        ) {
            if (dmg) {
                LabeledRangeSlider(
                    label = "Damaged time",
                    value = minCov..maxCov,
                    valueRange = 0f..30f,
                    steps = 14,
                    valueText = if (maxCov.roundToInt() == 0) "Never"
                    else "${minCov.roundToInt()}-${maxCov.roundToInt()}% of the time",
                    onValueChange = { r ->
                        minCov = r.start; maxCov = r.endInclusive
                        RadioEffects.setCdDamageMinCoverage(context, r.start.roundToInt())
                        RadioEffects.setCdDamageMaxCoverage(context, r.endInclusive.roundToInt())
                    },
                    accent = accent, text = text, muted = muted
                )
                LabeledRangeSlider(
                    label = "Glitch length",
                    value = minDur..maxDur,
                    valueRange = 0.05f..5f,
                    valueText = "%.2fs - %.2fs".format(minDur, maxDur),
                    onValueChange = { r ->
                        minDur = r.start; maxDur = r.endInclusive
                        RadioEffects.setCdDamageMinDuration(context, r.start)
                        RadioEffects.setCdDamageMaxDuration(context, r.endInclusive)
                    },
                    accent = accent, text = text, muted = muted
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Harshness", color = text, fontSize = 12.sp)
                    Text("${(sev * 100).roundToInt()}%", color = accent, fontSize = 12.sp)
                }
                Slider(
                    value = sev,
                    onValueChange = { v -> sev = v; RadioEffects.setCdDamageSeverity(context, v) },
                    valueRange = 0f..1f
                )
                Text("Low: ticks and dropouts. High: skipping and digital hash.", color = muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun DiscRow(
    slot: Int, current: String, albums: List<String>, onPick: (String) -> Unit, text: Color, accent: Color
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Disc ${slot + 1}", color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp))
        Box(Modifier.weight(1f)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Pal90s.chip)
                    .border(1.dp, Pal90s.violetDeep, RoundedCornerShape(6.dp))
                    .clickable { menuOpen = true }
                    .padding(vertical = 9.dp, horizontal = 10.dp)
            ) {
                Text(
                    if (current.isEmpty()) "(empty)" else current,
                    color = if (current.isEmpty()) Pal90s.lavender else text,
                    fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("(empty)") }, onClick = { menuOpen = false; onPick("") })
                albums.forEach { a ->
                    DropdownMenuItem(text = { Text(a) }, onClick = { menuOpen = false; onPick(a) })
                }
            }
        }
    }
}
