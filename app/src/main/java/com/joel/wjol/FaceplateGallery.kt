package com.joel.wjol

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One faceplate in gallery order. id "" is the original 90s WJOL unit. */
class GalleryEntry(val id: String, val brand: String, val model: String, val thumb: Int, val section: String)

object FpGallery {
    const val RADIO = "Radio units"
    const val CD = "CD changers"
    const val HOME = "Home receivers"
    val sections = listOf(RADIO, CD, HOME)

    /** Gallery order (sections top to bottom). The hidden tap zones follow this same order. */
    val entries: List<GalleryEntry> by lazy {
        val all = FpModels.all.map {
            GalleryEntry(it.id, it.brand, it.model, it.thumb, if (it.id == CD_FACEPLATE_ID) CD else HOME)
        }
        listOf(GalleryEntry("", "90s WJOL", "ORIGINAL", R.drawable.fpm_original_thumb, RADIO)) +
            all.filter { it.section == CD } + all.filter { it.section == HOME }
    }
    val ids: List<String> get() = entries.map { it.id }
}

/**
 * The faceplate gallery. It fills the area under the Setup header and stripe.
 * Units sit in collapsible sections. Tap a picture to highlight it, then SELECT.
 * The arrow leaves unchanged.
 */
@Composable
fun FaceplateGallery(
    engine: RadioEngine,
    current: String,
    theme: Theme, onThemeSelected: (Theme) -> Unit,
    fpSize: Int, onFpSize: (Int) -> Unit,
    fpAlpine: Boolean, onFpAlpine: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(current) }
    val discsEmpty = engine.cdAlbums.all { it.isEmpty() }
    val secOpen = remember {
        androidx.compose.runtime.mutableStateMapOf(
            FpGallery.RADIO to false, FpGallery.CD to false, FpGallery.HOME to false
        )
    }
    var surroundMenu by remember { mutableStateOf(false) }
    var styleMenu by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Pal90s.panel, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { Sfx.click(context); onBack() }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) { BackCaret(Pal90s.teal, size = 26.dp) }
            Spacer(Modifier.width(24.dp))
            val changed = pending != current
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (changed) Pal90s.pink else Pal90s.violetDeep)
                    .clickable(enabled = changed) { Sfx.click(context); onSelect(pending) }
                    .padding(horizontal = 22.dp, vertical = 9.dp)
            ) {
                Text(
                    "SELECT", fontSize = 16.sp, fontWeight = FontWeight.Black,
                    color = if (changed) Color.Black else Pal90s.lavender
                )
            }
            Spacer(Modifier.width(24.dp))
            Box {
                Row(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Pal90s.chip)
                        .border(1.dp, Pal90s.violetDeep, RoundedCornerShape(8.dp))
                        .clickable { Sfx.click(context); surroundMenu = true }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Surround: ", color = Pal90s.lavender, fontSize = 14.sp)
                    Text(SurroundState.current.label, color = Pal90s.yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("  \u25BE", color = Pal90s.lavender, fontSize = 14.sp)
                }
                BrandedMenu(expanded = surroundMenu, onDismiss = { surroundMenu = false }) {
                    Surround.values().forEach { sv ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = {
                                Text(
                                    sv.label,
                                    color = if (sv == SurroundState.current) Pal90s.yellow else Pal90s.white,
                                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                                )
                            },
                            onClick = { SurroundState.choose(context, sv); surroundMenu = false }
                        )
                    }
                }
            }
            if (current.isEmpty()) {
                // Glass style, dash and preset-key look belong to the original unit only.
                Spacer(Modifier.width(24.dp))
                Box {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Pal90s.chip)
                            .border(1.dp, Pal90s.violetDeep, RoundedCornerShape(8.dp))
                            .clickable { Sfx.click(context); styleMenu = true }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Style", color = Pal90s.lavender, fontSize = 14.sp)
                        Text("  \u25BE", color = Pal90s.lavender, fontSize = 14.sp)
                    }
                    BrandedMenu(expanded = styleMenu, onDismiss = { styleMenu = false }) {
                        @Composable fun head(t: String) =
                            Text(t, color = Pal90s.teal, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        @Composable fun item(t: String, on: Boolean, click: () -> Unit) =
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(t, color = if (on) Pal90s.yellow else Pal90s.white, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) },
                                onClick = { Sfx.click(context); click() }
                            )
                        head("GLASS")
                        Theme.choices.forEach { t -> item(t.label, t == theme) { onThemeSelected(t) } }
                        head("DASH")
                        HuLayouts.all.forEachIndexed { i, l -> item(l.label, i == fpSize) { onFpSize(i) } }
                        head("PRESET KEYS")
                        item("Classic", !fpAlpine) { onFpAlpine(false) }
                        item("Alpine glow", fpAlpine) { onFpAlpine(true) }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.lazy.LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FpGallery.sections.forEachIndexed { si, sec ->
                val list = FpGallery.entries.filter { it.section == sec }
                if (list.isEmpty()) return@forEachIndexed
                item(key = "h_$sec") {
                    Column {
                        if (si > 0) {
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Pal90s.violetDeep.copy(alpha = 0.6f)))
                            Spacer(Modifier.height(6.dp))
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { secOpen[sec] = !(secOpen[sec] ?: false) }
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(if (secOpen[sec] == true) "\u25BE" else "\u25B8", color = Pal90s.teal, fontSize = 20.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(sec, color = Pal90s.white, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Text("${list.size}", color = Pal90s.lavender, fontSize = 15.sp)
                        }
                    }
                }
                if (secOpen[sec] == true) {
                    items(list.chunked(2), key = { row -> "r_" + row.first().id }) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { e ->
                                Box(Modifier.weight(1f)) {
                                    GalleryCard(e, e.id == pending, e.id == current, discsEmpty) { Sfx.click(context); pending = e.id }
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryCard(e: GalleryEntry, sel: Boolean, active: Boolean, discsEmpty: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Pal90s.chip)
            .border(if (sel) 3.dp else 1.dp, if (sel) Pal90s.pink else Pal90s.violetDeep, shape)
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Image(
            painter = painterResource(e.thumb),
            contentDescription = null,
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(5.dp))
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                e.brand, color = if (sel) Pal90s.yellow else Pal90s.white,
                fontSize = 23.sp, fontWeight = FontWeight.Black, maxLines = 1
            )
            Spacer(Modifier.width(10.dp))
            Text(e.model, color = Pal90s.lavender, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.weight(1f))
            if (active) Text("ACTIVE", color = Pal90s.teal, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        if (e.id == CD_FACEPLATE_ID && discsEmpty) {
            Text("6 discs empty, tap to set up", color = Pal90s.yellow, fontSize = 14.sp)
        }
    }
}

/**
 * Invisible tap strip along the bottom of the screen. The first zone cycles to
 * the next faceplate, the rest jump straight to one faceplate each, in gallery
 * order. They only swap the picture; the radio source never changes here.
 */
@Composable
fun FaceplateTapZones(
    current: String,
    model: FpModel?,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        // Only the black strip under the faceplate, so the real keys stay clear.
        val h: Dp = with(density) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            if (model == null) 34.dp else {
                val ft = model.fit(wPx, hPx, surroundPad(SurroundState.current, wPx))
                val below = hPx - (ft.top + model.unit.b * ft.sc)
                maxOf(below.toDp(), 34.dp)
            }
        }
        val ids = FpGallery.ids
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(h)) {
            // zone 0 = cycle forward, zones 1..n = jump
            Box(Modifier.weight(1f).fillMaxSize().clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {
                val i = ids.indexOf(current).let { if (it < 0) 0 else it }
                onPick(ids[(i + 1) % ids.size])
            })
            ids.forEach { id ->
                Box(Modifier.weight(1f).fillMaxSize().clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) { if (id != current) onPick(id) })
            }
        }
    }
}
