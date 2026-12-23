package com.monfinancer.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monfinancer.core.Category
import com.monfinancer.core.Entry
import com.monfinancer.core.Direction
import com.monfinancer.core.Rupiah
import com.monfinancer.core.Source
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm")
fun LocalDate.short(): String = format(DAY)
fun LocalDate.withYear(): String = format(DAY_YEAR)
fun LocalTime.clock(): String = format(CLOCK)
fun YearMonth.long(): String = format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))

val Numbers = TextStyle(fontFeatureSettings = "tnum")

@Composable
fun Page(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Header(title, subtitle, onBack)
        content()
    }
}

@Composable
fun Header(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(R("back"), "Back") }
        Column {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
            if (subtitle != null) Quiet(subtitle)
        }
    }
}

@Composable
fun Block(color: Color = MaterialTheme.colorScheme.surfaceContainerLow, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable () -> Unit = { Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp), content = content) }
    if (onClick == null) Surface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp), color, content = body)
    else Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = color, content = body)
}

@Composable
fun Heading(text: String, side: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f).semantics { heading() }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    side()
}

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier, color = color, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
fun Money(amount: Long, size: Int = 15, color: Color = Color.Unspecified, modifier: Modifier = Modifier) =
    Text(Rupiah.format(amount), modifier, color = color, fontSize = size.sp, fontWeight = FontWeight.SemiBold, style = Numbers, maxLines = 1)

@Composable
fun Tag(text: String, good: Boolean) = Text(
    text, Modifier.background(if (good) MaterialTheme.colorScheme.primaryContainer else extra.warningSoft, RoundedCornerShape(8.dp)).padding(8.dp, 3.dp),
    color = if (good) MaterialTheme.colorScheme.onPrimaryContainer else extra.onWarningSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
)

@Composable
fun Bar(fraction: Float, color: Color = MaterialTheme.colorScheme.primary, height: Dp = 6.dp) =
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(extra.track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).clip(CircleShape).background(color))
    }

@Composable
fun R(name: String) = painterResource(icon(name))

@DrawableRes
fun icon(name: String): Int = when (name) {
    "home" -> com.monfinancer.R.drawable.ic_home
    "plan" -> com.monfinancer.R.drawable.ic_plan
    "scan" -> com.monfinancer.R.drawable.ic_scan
    "sync" -> com.monfinancer.R.drawable.ic_sync
    "settings" -> com.monfinancer.R.drawable.ic_settings
    "back" -> com.monfinancer.R.drawable.ic_back
    "add" -> com.monfinancer.R.drawable.ic_add
    "warning" -> com.monfinancer.R.drawable.ic_warning
    else -> com.monfinancer.R.drawable.ic_next
}

@Composable
fun EntryLine(e: Entry, onClick: () -> Unit) = Surface(onClick, Modifier.fillMaxWidth(), color = Color.Transparent) {
    Row(Modifier.padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), Alignment.Center) {
            Text(e.merchant.filter { it.isLetterOrDigit() }.take(1).uppercase().ifEmpty { "?" }, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(e.merchant, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Quiet("${e.category.label} · " + when (e.source) { Source.MANUAL -> "Added by hand"; Source.NOTIFICATION -> "Bank alert"; Source.RECEIPT -> "Receipt only" })
        }
        Text(
            (if (e.direction == Direction.IN) "+" else "−") + Rupiah.format(e.amount).removePrefix("Rp "), style = Numbers, fontWeight = FontWeight.SemiBold,
            color = if (e.direction == Direction.IN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Digits only in [value]; dots are drawn, not stored. */
@Composable
fun MoneyField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, help: String? = null) = OutlinedTextField(
    value, { onChange(it.filter(Char::isDigit).trimStart('0').take(12)) }, modifier.fillMaxWidth(), label = { Text(label) }, prefix = { Text("Rp ") },
    supportingText = help?.let { { Text(it) } }, singleLine = true, visualTransformation = Dots,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next)
)

fun Long.digits(): String = if (this <= 0) "" else toString()
fun String.amount(): Long = toLongOrNull() ?: 0

private object Dots : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        fun dotsBefore(i: Int) = (1..i).count { it < raw.length && (raw.length - it) % 3 == 0 }
        val out = buildString { raw.forEachIndexed { i, c -> if (i > 0 && (raw.length - i) % 3 == 0) append('.'); append(c) } }
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + if (offset == 0) 0 else dotsBefore(offset)
            override fun transformedToOriginal(offset: Int) = out.take(offset).count(Char::isDigit)
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Choice(label: String, value: T, options: List<T>, name: (T) -> String, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }, modifier) {
        OutlinedTextField(name(value), {}, Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(), readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, singleLine = true)
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem({ Text(name(o)) }, { open = false; onPick(o) }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(label: String, date: LocalDate, modifier: Modifier = Modifier, onPick: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton({ open = true }, modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(6.dp)) {
        Text("$label: ${date.withYear()}", Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Start)
    }
    if (open) {
        val state = rememberDatePickerState(
            date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate() <= LocalDate.now()
            }
        )
        DatePickerDialog({ open = false }, {
            TextButton({
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                open = false
            }) { Text("OK") }
        }, dismissButton = { TextButton({ open = false }) { Text("Cancel") } }) { DatePicker(state) }
    }
}

@Composable
fun Ask(title: String, text: String, yes: String, onYes: () -> Unit, onNo: () -> Unit) = AlertDialog(
    onNo, { TextButton({ onNo(); onYes() }) { Text(yes, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onNo) { Text("Cancel") } }, title = { Text(title) }, text = { Text(text) }
)
