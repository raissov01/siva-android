package kz.siva.app.services

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSObject
import platform.posix.memcpy

private var keepDelegate: NSObject? = null

/** UIDocumentPicker (review-compiled: first real build on a Mac, docs/IOS-ON-MAC.md) */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberFilePicker(mimes: List<String>, maxBytes: Int, onPicked: (PickedFile?) -> Unit): () -> Unit = {
    val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
            val data = url?.let { NSData.dataWithContentsOfURL(it) }
            onPicked(if (url != null && data != null) PickedFile(url.lastPathComponent ?: "file", "application/octet-stream", data.toByteArray()) else null)
        }
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onPicked(null)
    }
    keepDelegate = delegate
    val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData))
    picker.delegate = delegate
    UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, true, null)
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { memcpy(it.addressOf(0), bytes, length) } }

/** phase 3: CIQRCodeGenerator; the pickup code above is enough at the counter */
@Composable
actual fun QrImage(text: String, modifier: Modifier) { Text("QR: iOS — phase 3", modifier) }
