package com.monfinancer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.monfinancer.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

fun interface ReceiptReader {
    suspend fun read(photo: Uri): ReceiptFields
}

/** ML Kit's bundled text recogniser, followed by the rules in [ReceiptParser]. */
class MlKitReceiptReader(private val context: Context) : ReceiptReader {
    private val recogniser by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun read(photo: Uri): ReceiptFields = withContext(Dispatchers.Default) {
        val quads = recognise(load(photo)).textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val p = line.cornerPoints?.takeIf { it.size == 4 } ?: return@mapNotNull null
            fun x(i: Int) = p[i].x.toFloat()
            fun y(i: Int) = p[i].y.toFloat()
            TextQuad(line.text, x(0), y(0), x(1), y(1), x(2), y(2), x(3), y(3))
        }
        ReceiptParser.parse(deskew(quads), LocalDate.now())
    }

    private fun load(photo: Uri): InputImage {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return InputImage.fromFilePath(context, photo)
        // Shrinks very large photos to save memory. ImageDecoder also turns the photo upright.
        val bitmap: Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, photo)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > MAX_SIDE) decoder.setTargetSize(info.size.width * MAX_SIDE / longest, info.size.height * MAX_SIDE / longest)
        }
        return InputImage.fromBitmap(bitmap, 0)
    }

    private suspend fun recognise(image: InputImage): Text = suspendCancellableCoroutine { next ->
        recogniser.process(image).addOnSuccessListener { next.resume(it) }.addOnFailureListener { next.resumeWithException(it) }
    }

    private companion object { const val MAX_SIDE = 3000 }
}
