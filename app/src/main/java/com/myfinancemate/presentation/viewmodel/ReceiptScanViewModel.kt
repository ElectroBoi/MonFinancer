package com.myfinancemate.presentation.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.myfinancemate.domain.service.ReceiptData
import com.myfinancemate.domain.service.ReceiptScanner
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

sealed interface ReceiptScanState {
    data object Idle : ReceiptScanState
    data object Scanning : ReceiptScanState
    data class Done(val data: ReceiptData) : ReceiptScanState
    data class Failed(val message: String) : ReceiptScanState
}

@HiltViewModel
class ReceiptScanViewModel @Inject constructor(
    private val scanner: ReceiptScanner
) : ViewModel() {

    private val _state = MutableStateFlow<ReceiptScanState>(ReceiptScanState.Idle)
    val state: StateFlow<ReceiptScanState> = _state

    /**
     * Scans [uri]. When [tempFile] is given (a photo the app just took), it is deleted
     * afterwards so receipt images are not kept on the device.
     */
    fun scan(uri: Uri, tempFile: File? = null) {
        _state.value = ReceiptScanState.Scanning
        viewModelScope.launch {
            _state.value = try {
                ReceiptScanState.Done(scanner.scan(uri))
            } catch (e: Exception) {
                ReceiptScanState.Failed(e.message ?: "Could not read the receipt")
            } finally {
                tempFile?.delete()
            }
        }
    }

    fun reset() {
        _state.value = ReceiptScanState.Idle
    }
}
