package com.monfinancer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.monfinancer.core.*
import com.monfinancer.data.*
import com.monfinancer.ui.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Opens the real app and walks through it. Set the "shots" system property to a folder to keep pictures. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class ScreensTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val app get() = ui.activity.application as MonFinancerApp

    private fun shot(name: String) {
        val folder = System.getProperty("shots") ?: return
        ui.waitForIdle()
        val view = ui.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        ui.runOnUiThread { view.draw(Canvas(bitmap)) }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    /** Database results reach the screen through the main thread, which only runs here when told to. */
    private fun until(what: String, met: () -> Boolean) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idle()
            ui.waitForIdle()
            if (met()) return
            Thread.sleep(50)
        }
        fail("Never happened: $what")
    }
    private fun shown(text: String) = ui.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun see(text: String) = until("\"$text\" on screen") { shown(text) }
    private fun tab(name: String) = ui.onNode(hasText(name) and hasClickAction() and isSelectable()).performClick()
    private fun sample() = runBlocking { SampleData.load(app.store, LocalDateTime.now().withNano(0)) }

    @Test fun emptyApp() {
        see("Start with your balance"); shot("0-empty")
        listOf("Plan" to "Enter your current balance", "Receipts" to "Bank alerts are off", "Settings" to "Read bank alerts").forEach { (t, s) -> tab(t); see(s) }
        ui.onNodeWithText("Read bank alerts").performClick(); see("Android needs your permission"); assertTrue(app.store.settings.now.readAlerts)
        shot("5-settings-permission")
        ui.onNodeWithText("Read bank alerts").performClick(); see("Android sends no notifications"); assertFalse(app.store.settings.now.readAlerts)
    }

    @Test fun homeAndTransactions() {
        sample(); see("Safe to spend until payday"); see("About Rp"); shot("1-home")
        ui.onNodeWithText("Recent").performScrollTo(); ui.onNodeWithText("Add transaction").performScrollTo(); shot("1-home-lower")
        ui.onNodeWithText("See all").performScrollTo().performClick(); see("Search by name"); shot("1-all")
    }

    @Test fun planScreen() {
        sample(); see("Safe to spend"); tab("Plan"); see("Lowest point"); see("Holt-Winters"); shot("4-plan")
        ui.onNodeWithText("180 days").performClick(); ui.onNodeWithText("Edit goal").performScrollTo(); shot("4-plan-lower")
        see("Kost Melati"); see("Gaji PT Maju Jaya"); see("Emergency fund")
    }

    @Test fun reviewAndLinkReceipts() {
        sample(); see("receipts to check"); tab("Receipts"); see("Sinar Mart"); see("Rp 2.500 more"); shot("3-sync")
        ui.onNodeWithText("Link them").performScrollTo().performClick()
        until("pair linked") { !shown("Link them") }
        ui.onNodeWithText("Waiting for a bank payment").assertExists()
    }

    @Test fun checkScannedReceipt() {
        see("Start with your balance"); tab("Scan"); see("Open camera"); shot("2-scan")
        val vm = androidx.lifecycle.ViewModelProvider(ui.activity)[MoneyViewModel::class.java]
        vm.scan.value = ScanState.Review(
            ReceiptFields(Field(54_000L, 0.99), Field("Kopi Kanan", 0.9), Field(LocalDate.now(), 0.97), LocalTime.of(0, 1), "4821", true), Category.DINING
        )
        see("The numbers on the receipt add up"); shot("2-scan-review")
        ui.onNodeWithText("Save and find bank payment").performScrollTo().performClick()
        see("Waiting for a bank payment"); see("Kopi Kanan")
    }

    @Test @Config(sdk = [34], qualifiers = "w390dp-h844dp-night-xhdpi") fun darkSettings() {
        sample(); see("Safe to spend"); shot("6-home-dark"); tab("Settings"); see("Your data stays on this phone"); shot("5-settings-dark")
    }
}
