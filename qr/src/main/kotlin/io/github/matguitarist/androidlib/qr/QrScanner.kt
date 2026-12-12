package io.github.matguitarist.androidlib.qr

import android.content.Context
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Outcome of launching Google Play Services' QR code scanner. */
sealed interface QrScanResult {
    data class Scanned(val rawValue: String) : QrScanResult
    data object Cancelled : QrScanResult
    data class Failed(val cause: Throwable) : QrScanResult
}

/**
 * Thin wrapper around Play Services' `GmsBarcodeScanning` for QR codes, shipping the R8 full-mode
 * consumer ProGuard rules required by `firebase-components` / ML Kit.
 */
object QrScanner {
    fun scan(
        context: Context,
        autoZoom: Boolean = true,
        onResult: (QrScanResult) -> Unit,
    ) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .apply { if (autoZoom) enableAutoZoom() }
            .build()
        runCatching {
            GmsBarcodeScanning.getClient(context, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue
                    onResult(if (raw != null) QrScanResult.Scanned(raw) else QrScanResult.Cancelled)
                }
                .addOnCanceledListener {
                    onResult(QrScanResult.Cancelled)
                }
                .addOnFailureListener { error ->
                    onResult(QrScanResult.Failed(error))
                }
        }.onFailure { error ->
            onResult(QrScanResult.Failed(error))
        }
    }

    suspend fun scan(context: Context, autoZoom: Boolean = true): QrScanResult =
        suspendCancellableCoroutine { cont ->
            scan(context, autoZoom) { result ->
                if (cont.isActive) cont.resume(result)
            }
        }
}
