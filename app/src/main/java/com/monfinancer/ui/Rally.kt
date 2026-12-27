/*
 * Ring, tab row, account bars and segmented rule adapted from Rally (Copyright The Android Open Source Project,
 * Apache License 2.0) and changed for MonFinancer. See licenses/README.md.
 */
package com.monfinancer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monfinancer.core.Rupiah

data class Slice(val amount: Long, val color: Color)

/** Thin ring that draws itself in, with [content] in the middle. */
@Composable
fun Ring(slices: List<Slice>, content: @Composable ColumnScope.() -> Unit) {
    val shown = slices.filter { it.amount > 0 }.ifEmpty { listOf(Slice(1, Rally.Raised)) }
    val total = shown.sumOf { it.amount }.toFloat()
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val angle by animateFloatAsState(if (started) 360f else 0f, tween(900, 150, LinearOutSlowInEasing), label = "ring")
    val shift by animateFloatAsState(if (started) 30f else 0f, tween(900, 150, CubicBezierEasing(0f, 0.75f, 0.35f, 0.85f)), label = "turn")
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), Alignment.Center) {
        Canvas(Modifier.widthIn(max = 300.dp).fillMaxWidth(0.86f).aspectRatio(1f)) {
            val stroke = Stroke(5.dp.toPx())
            val side = size.minDimension - stroke.width
            val gap = if (shown.size > 1) 1.8f else 0f
            var start = shift - 90f
            shown.forEach { s ->
                val sweep = s.amount / total * angle
                drawArc(s.color, start + gap / 2, (sweep - gap).coerceAtLeast(0.6f), false, Offset(stroke.width / 2, stroke.width / 2), Size(side, side), style = stroke)
                start += sweep
            }
        }
        Column(Modifier.fillMaxWidth(0.72f), horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

@Composable
fun BigMoney(amount: Long, modifier: Modifier = Modifier) {
    val text = Rupiah.format(amount)
    Text(text, modifier, fontFamily = Eczar, fontWeight = FontWeight.SemiBold, fontSize = if (text.length <= 12) 36.sp else if (text.length <= 14) 31.sp else 25.sp,
        lineHeight = 44.sp, letterSpacing = 0.sp, maxLines = 1, style = Numbers)
}

/** Overview card: title, one large figure, a rule split in proportion, then rows. */
@Composable
fun FigureCard(title: String, amount: Long?, slices: List<Slice>, onSeeAll: (() -> Unit)? = null, more: String = "SEE ALL", rows: @Composable ColumnScope.() -> Unit) =
    Surface(Modifier.fillMaxWidth(), color = Rally.Card) {
        Column {
            Column(Modifier.padding(16.dp, 14.dp, 16.dp, 8.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                if (amount != null) BigMoney(amount)
            }
            Row(Modifier.fillMaxWidth()) {
                slices.filter { it.amount > 0 }.ifEmpty { listOf(Slice(1, Rally.Ground)) }.forEach { Spacer(Modifier.weight(it.amount.toFloat()).height(2.dp).background(it.color)) }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = if (onSeeAll == null) 6.dp else 0.dp), content = rows)
            if (onSeeAll != null) TextLink(onSeeAll, Modifier.fillMaxWidth().height(48.dp)) { Text(more) }
        }
    }

/** Row with the coloured bar that ties it to its slice. */
@Composable
fun BarRow(color: Color, title: String, detail: String, amount: String, modifier: Modifier = Modifier, last: Boolean = false, amountColor: Color = Color.White, under: String? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Spacer(Modifier.size(4.dp, 36.dp).background(color))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Quiet(detail)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, color = amountColor, style = Numbers, fontSize = 18.sp, lineHeight = 22.sp, maxLines = 1)
            if (under != null) Quiet(under)
        }
    }
    if (!last) HorizontalDivider(color = Rally.Ground)
}

@Composable
fun RallyTabs(current: Tab?, onPick: (Tab) -> Unit) = Row(Modifier.fillMaxWidth().height(60.dp).selectableGroup()) {
    Tab.entries.forEach { t ->
        val on = t == current
        val tint by animateColorAsState(if (on) Color.White else Color.White.copy(alpha = 0.6f), tween(150), label = "tab")
        Row(
            Modifier.weight(if (on) 2.1f else 1f).fillMaxHeight().animateContentSize().selectable(on, role = Role.Tab) { onPick(t) }
                .semantics { contentDescription = t.label },
            Arrangement.Center, Alignment.CenterVertically
        ) {
            Icon(R(t.icon), null, tint = tint)
            if (on) Text(t.label.uppercase(), Modifier.padding(start = 7.dp).clearAndSetSemantics { }, color = tint, fontWeight = FontWeight.Bold, letterSpacing = 0.sp,
                // Five tabs share one row, so this label keeps its size when the system text size grows.
                fontSize = with(LocalDensity.current) { 14.dp.toSp() }, maxLines = 1, softWrap = false)
        }
    }
}

private val Square = androidx.compose.foundation.shape.RoundedCornerShape(2.dp)

@Composable
fun MainButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, Square, content = content)

@Composable
fun SideButton(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    FilledTonalButton(onClick, modifier.heightIn(min = 48.dp), shape = Square,
        colors = ButtonDefaults.filledTonalButtonColors(Rally.Raised, Color.White), content = content)

@Composable
fun TextLink(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding, content: @Composable RowScope.() -> Unit) =
    TextButton(onClick, modifier, enabled, Square, contentPadding = contentPadding, content = content)
