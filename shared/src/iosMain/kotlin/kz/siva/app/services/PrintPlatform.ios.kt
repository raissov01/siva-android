package kz.siva.app.services

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.NSFileHandle
import platform.Foundation.fileHandleForReadingFromURL
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.darwin.NSObject
import platform.posix.memcpy

private var keepDelegate: NSObject? = null

/**
 * UIDocumentPicker. Like Android, the file is read off the main thread and never past [maxBytes] + 1 bytes (a huge file
 * picked by mistake neither freezes the screen nor fills the memory): a bigger one comes back [PickedFile.tooLarge].
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberFilePicker(mimes: List<String>, maxBytes: Int, onPicked: (PickedFile?) -> Unit): () -> Unit = {
    val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
        override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
            val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL ?: run { onPicked(null); return }
            dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u)) {
                // a picked file outside the app's container is security-scoped
                val scoped = url.startAccessingSecurityScopedResource()
                val picked = try {
                    readAtMost(url, maxBytes)?.let { (bytes, over) -> PickedFile(url.lastPathComponent ?: "file", "application/octet-stream", bytes, tooLarge = over) }
                } finally {
                    if (scoped) url.stopAccessingSecurityScopedResource()
                }
                dispatch_async(dispatch_get_main_queue()) { onPicked(picked) }
            }
        }
        override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onPicked(null)
    }
    keepDelegate = delegate
    val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeData))
    picker.delegate = delegate
    UIApplication.sharedApplication.keyWindow?.rootViewController?.presentViewController(picker, true, null)
}

/** at most [max] + 1 bytes of the file; the flag: there were more than [max]. null when it cannot be read */
@OptIn(ExperimentalForeignApi::class)
private fun readAtMost(url: NSURL, max: Int): Pair<ByteArray, Boolean>? {
    val h = NSFileHandle.fileHandleForReadingFromURL(url, error = null) ?: return null
    return try {
        val data = h.readDataUpToLength((max.toLong() + 1).toULong(), error = null) ?: return null
        val bytes = data.toByteArray()
        bytes to (bytes.size > max)
    } finally {
        h.closeAndReturnError(null)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { b -> if (b.isNotEmpty()) b.usePinned { memcpy(it.addressOf(0), bytes, length) } }

/** phase 3: CIQRCodeGenerator; the pickup code above is enough at the counter */
@Composable
actual fun QrImage(text: String, modifier: Modifier) { Text("QR: iOS — phase 3", modifier) }
