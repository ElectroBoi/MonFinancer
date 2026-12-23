package com.myfinancemate.domain.service

import android.net.Uri

/** Reads a receipt photo and returns the fields it could find. Runs fully on-device. */
interface ReceiptScanner {
    suspend fun scan(imageUri: Uri): ReceiptData
}
