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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
class GalleryEntry(val id: String, val brand: String, val model: String, val thumb: Int)

object FpGallery {
    /** Gallery order. The hidden tap zones follow this same order. */
    val entries: List<GalleryEntry> by lazy {
        listOf(GalleryEntry("", "90s WJOL", "ORIGINAL UNIT", R.drawable.headunit_k_on)) +
            FpModels.all.map { GalleryEntry(it.id, it.brand, it.model, it.thumb) }
    }
    val ids: List<String> get() = entries.map { it.id }
}

/**
 * The faceplate gallery. It fills the area under the Setup header and stripe.
 * Tap a picture to highlight it, then SELECT to confirm. BACK leaves unchanged.
 */
@Composable
fun FaceplateGallery(
    engine: RadioEngine,
    current: String,
    onBack: () -> Unit,
    onSelect: (String) -> Unit
) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf(current) }
    val discsEmpty = engine.cdAlbums.all { it.isEmpty() }

    Column(Modifier.fillMaxSize().background(Pal90s.panel, RoundedCornerShape(10.dp)).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .border(1.dp, Pal90s.teal, RoundedCornerShape(8.dp))
                    .clickable { Sfx.click(context); onBack() }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) { Text("◀  BACK", color = Pal90s.teal, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.width(14.dp))
            Text("Faceplates", color = Pal90s.white, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.weight(1f))
            val changed = pending != current
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (changed) Pal90s.pink else Pal90s.violetDeep)
                    .clickable(enabled = changed) { Sfx.click(context); onSelect(pending) }
                    .padding(horizontal = 22.dp, vertical = 8.dp)
            ) {
                Text(
                    "SELECT", fontSize = 15.sp, fontWeight = FontWeight.Black,
                    color = if (changed) Color.Black else Pal90s.lavender
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Surround", color = Pal90s.teal, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Surround.values().forEach { sv ->
                val on = SurroundState.current == sv
                Box(
                    Modifier
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) Pal90s.pink else Pal90s.chip)
                        .border(1.dp, if (on) Pal90s.pink else Pal90s.violetDeep, RoundedCornerShape(8.dp))
                        .clickable { Sfx.click(context); SurroundState.choose(context, sv) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(sv.label, color = if (on) Color.Black else Pal90s.white, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(FpGallery.entries) { e ->
                val sel = e.id == pending
                val shape = RoundedCornerShape(10.dp)
                Column(
                    Modifier
                        .clip(shape)
                        .background(Pal90s.chip)
                        .border(if (sel) 3.dp else 1.dp, if (sel) Pal90s.pink else Pal90s.violetDeep, shape)
                        .clickable { Sfx.click(context); pending = e.id }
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
                            fontSize = 20.sp, fontWeight = FontWeight.Black, maxLines = 1
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(e.model, color = Pal90s.lavender, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Spacer(Modifier.weight(1f))
                        if (e.id == current) Text("ACTIVE", color = Pal90s.teal, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (e.id == CD_FACEPLATE_ID && discsEmpty) {
                        Text("6 discs empty, tap to set up", color = Pal90s.yellow, fontSize = 12.sp)
                    }
                }
            }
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
                val sc = minOf(wPx / model.imgW, hPx / model.imgH)
                val below = (hPx - sc * model.imgH) / 2f + sc * (model.imgH - model.unit.b)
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
