package com.myfinancemate.data.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.myfinancemate.domain.service.OcrLine
import com.myfinancemate.domain.service.ReceiptData
import com.myfinancemate.domain.service.ReceiptParser
import com.myfinancemate.domain.service.ReceiptScanner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Receipt OCR with ML Kit's bundled Latin text recognizer. The model ships inside the APK,
 * so recognition works offline and without Google Play services; no image leaves the device.
 */
@Singleton
class MlKitReceiptScanner @Inject constructor(
    @ApplicationContext private val context: Context
) : ReceiptScanner {

    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun scan(imageUri: Uri): ReceiptData {
        // fromFilePath reads EXIF so rotated camera photos are recognised upright.
        val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, imageUri) }
        val text = recognize(image)
        val lines = text.textBlocks.flatMap { block ->
            block.lines.map { line ->
                val box = line.boundingBox
                OcrLine(
                    text = line.text,
                    left = box?.left ?: 0,
                    top = box?.top ?: 0,
                    bottom = box?.bottom ?: 0
                )
            }
        }
        return withContext(Dispatchers.Default) { ReceiptParser.parse(lines) }
    }

    private suspend fun recognize(image: InputImage): Text = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { cont.resume(it) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }
}
