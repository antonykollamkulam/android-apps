package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** v3 top-level tabs (PLAN.md §2). [Dest] stays as it was; every Dest belongs to one tab. */
enum class Tab(val label: String, val colors: TabColors, val on: () -> ImageVector, val off: () -> ImageVector) {
    HOME("Home", TabColors.HOME, { KidIcons.homeFill }, { KidIcons.home }),
    LEARN("Learn", TabColors.LEARN, { KidIcons.mapFill }, { KidIcons.map }),
    PUZZLES("Puzzles", TabColors.PUZZLES, { KidIcons.extensionFill }, { KidIcons.extension }),
    PLAY("Play", TabColors.PLAY, { KidIcons.cKnight }, { KidIcons.cKnight }),
    MASTERS("Masters", TabColors.MASTERS, { KidIcons.cCrown }, { KidIcons.cCrown });
}

fun Dest?.tab(): Tab = when (this) {
    null, Dest.TROPHIES, Dest.PARENTS -> Tab.HOME
    Dest.LEARN -> Tab.LEARN
    Dest.PUZZLES -> Tab.PUZZLES
    Dest.MATCH, Dest.CHALLENGES -> Tab.PLAY
    Dest.GM -> Tab.MASTERS
}

/** Opens the kid Help sheet from any screen's "?" button. */
val LocalKidHelp = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
private fun TabItem(t: Tab, selected: Boolean, modifier: Modifier, rail: Boolean, compact: Boolean = false, onClick: () -> Unit) {
    val pillW by animateDpAsState(if (selected) (if (rail) 64.dp else 68.dp) else 40.dp, spring(dampingRatio = 0.6f, stiffness = 500f), label = "pill")
    val tint by animateColorAsState(if (selected) t.colors.color else Kid.soft, spring(), label = "tint")
    val bump by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = 0.45f, stiffness = 400f), label = "bump")
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(modifier.clip(RoundedCornerShape(20.dp)).clickable(interactionSource = src, indication = ripple(bounded = true), onClick = onClick)
        .semantics(mergeDescendants = true) { this.selected = selected; role = Role.Tab }.padding(vertical = if (compact) 2.dp else 8.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.height(if (compact) 28.dp else 36.dp).then(if (rail) Modifier.width(if (compact) 48.dp else pillW) else Modifier.fillMaxWidth()).background(if (selected) t.colors.tintColor else Color.Transparent, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            KIcon(if (selected) t.on() else t.off(), tint, if (compact) 22.dp else if (rail) 30.dp else 28.dp, Modifier.graphicsLayer { scaleX = bump; scaleY = bump })
        }
        Text(t.label, fontFamily = Nunito, fontWeight = if (selected) FontWeight.Black else FontWeight.ExtraBold, fontSize = if (compact) 14.sp else if (rail) 20.sp else 15.sp, lineHeight = 18.sp,
            color = if (selected) tint else Kid.ink, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

/** Bottom bar for phones. All five tabs stay on screen, including at a large font. */
@Composable
fun KidBottomBar(current: Tab?, target: (Tab) -> Modifier, onTab: (Tab) -> Unit, state: AppState? = null, onGrownUps: () -> Unit = {}) {
    // Big system text must not squeeze the tab names into "Puz…" (D-12): the bar itself stops growing at 1.3x.
    val d = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, minOf(d.fontScale, 1.3f))) {
    Column(Modifier.fillMaxWidth().shadow(16.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), ambientColor = Color(0x221F2A44), spotColor = Color(0x331F2A44))
        .background(Kid.rail, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).navigationBarsPadding()) {
        if (state != null) Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TimePill(state, small = true); Spacer(Modifier.weight(1f)); GrownUpsKey(onGrownUps, label = false)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp)) {
            for (t in Tab.values()) TabItem(t, t == current, Modifier.weight(1f).heightIn(min = 64.dp).then(target(t)), rail = false) { onTab(t) }
        }
    }
    }
}

/** Rail for tablets / landscape: brand thumbnail (not a button) on top, then the 5 tabs. */
@Composable
fun KidRail(current: Tab?, compact: Boolean, target: (Tab) -> Modifier, onTab: (Tab) -> Unit, state: AppState? = null, onGrownUps: () -> Unit = {}) {
    val scale = minOf(androidx.compose.ui.platform.LocalDensity.current.fontScale, 1.3f)
    val dd = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(dd.density, scale)) {
    val railW = (if (compact) 96f * scale else 128f * scale).dp   // the compact rail grows with the font too, so "Masters" and "19 min left" are never cut
    Column(Modifier.fillMaxHeight().width(railW)
        .shadow(16.dp, RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp), ambientColor = Color(0x221F2A44), spotColor = Color(0x331F2A44))
        .background(Kid.rail, RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)).padding(vertical = if (compact) 4.dp else 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        // the tabs scroll when the screen is short; the time pill and the Grown-ups key are pinned below them and always visible
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 8.dp)) {
            if (!compact) {
                // UI-46: the best slot of the rail shows today's time (it was an inert logo)
                if (state != null) TimePill(state, small = true, iconless = true)
                else Image(painterResource(com.example.R.drawable.brand_super_knight), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)))
                Spacer(Modifier.height(12.dp))
            }
            for (t in Tab.values()) TabItem(t, t == current, Modifier.fillMaxWidth().padding(horizontal = 4.dp).then(target(t)), rail = true, compact = compact) { onTab(t) }
        }
        if (state != null) {
            Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
            if (compact) TimePill(state, small = true, iconless = true)
            GrownUpsKey(onGrownUps, label = false, vertical = !compact)
        }
    }
    }
}
