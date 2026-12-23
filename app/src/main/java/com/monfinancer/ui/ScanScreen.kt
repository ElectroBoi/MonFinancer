package com.monfinancer.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.monfinancer.core.*
import java.io.File
import java.time.LocalDate

@Composable
fun ScanScreen(vm: MoneyViewModel, today: LocalDate, onSaved: () -> Unit) {
    val context = LocalContext.current
    val state by vm.scan.collectAsStateWithLifecycle()
    // One fixed file, so the result still finds its photo if Android restarts the app behind the camera.
    val photo = remember { File(context.cacheDir, "receipts/receipt.jpg") }
    val photoUri = remember { photo.parentFile!!.mkdirs(); FileProvider.getUriForFile(context, "${context.packageName}.files", photo) }
    val camera = rememberLauncherForActivityResult(TakePicture()) { taken ->
        if (taken) vm.readReceipt(photoUri) { photo.delete() } else photo.delete()
    }
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) vm.readReceipt(uri) {} }

    Page("Scan receipt", "Read on this phone, then the photo is deleted") {
        when (val s = state) {
            is ScanState.Reading -> Block {
                Text("Reading the receipt", fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            is ScanState.Review -> ReviewReceipt(s, vm, today, onSaved)
            else -> {
                if (s is ScanState.Failed) Surface(color = extra.warningSoft, shape = MaterialTheme.shapes.large) {
                    Text(s.message, Modifier.fillMaxWidth().padding(14.dp), color = extra.onWarningSoft)
                }
                Block {
                    Heading("Take or choose a photo")
                    Quiet("Lay the receipt flat and fit all of it in the frame. The shop name, date and total should be easy to read.")
                    Button({
                        try { camera.launch(photoUri) } catch (e: ActivityNotFoundException) { vm.say("No camera app was found.") }
                    }, Modifier.fillMaxWidth().height(50.dp)) { Text("Open camera") }
                    OutlinedButton({ gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth().height(50.dp)) { Text("Choose from gallery") }
                    Quiet("Photos you choose from the gallery are left where they are.")
                }
            }
        }
    }
}

@Composable
private fun ReviewReceipt(s: ScanState.Review, vm: MoneyViewModel, today: LocalDate, onSaved: () -> Unit) {
    val f = s.fields
    var total by remember(s) { mutableStateOf(f.total?.value?.digits().orEmpty()) }
    var merchant by remember(s) { mutableStateOf(f.merchant?.value.orEmpty()) }
    var category by remember(s) { mutableStateOf(s.category) }
    var date by remember(s) { mutableStateOf(f.date?.value ?: today) }

    @Composable fun sure(confidence: Double?) = when {
        confidence == null -> Tag("Not found", false)
        confidence >= 0.85 -> Tag("Read clearly", true)
        else -> Tag("Please check", false)
    }
    Block {
        Heading("Check the details")
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Quiet("Total"); sure(f.total?.confidence) }
        MoneyField("Total", total, { total = it }, help = if (f.totalChecksOut && total.amount() == f.total?.value) "The numbers on the receipt add up to this." else null)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Quiet("Shop"); sure(f.merchant?.confidence) }
        OutlinedTextField(merchant, { merchant = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Shop") }, singleLine = true)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Quiet("Date" + if (f.time != null && date == f.date?.value) ", ${f.time!!.clock()}" else ""); sure(f.date?.confidence)
        }
        DateField("Date", date) { date = it }
        Choice("Category", category, Category.spending, { it.label }) { category = it }
        f.cardLast4?.let { Quiet("Paid with card ending $it") }
        Button({
            vm.saveReceipt(total.amount(), merchant.trim(), category, date, f.time.takeIf { date == f.date?.value }, f.cardLast4, onSaved)
        }, Modifier.fillMaxWidth().height(50.dp), enabled = total.amount() > 0 && merchant.isNotBlank()) { Text("Save and find bank payment") }
        TextButton({ vm.scan.value = ScanState.Ready }, Modifier.fillMaxWidth()) { Text("Discard and scan again") }
    }
}
