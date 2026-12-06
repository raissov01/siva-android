package kz.siva.app.services

import android.graphics.Bitmap
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * SAF document picker. The file is read off the main thread and never past [maxBytes] + 1 bytes (a 2 GB video picked by
 * mistake neither freezes the screen nor fills the memory): a bigger one comes back [PickedFile.tooLarge].
 */
@Composable
actual fun rememberFilePicker(mimes: List<String>, maxBytes: Int, onPicked: (PickedFile?) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val cb by rememberUpdatedState(onPicked)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) { cb(null); return@rememberLauncherForActivityResult }
        val cr = ctx.contentResolver
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                runCatching {
                    val name = cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"
                    cr.openInputStream(uri)?.use { readAtMost(it, maxBytes) }?.let { (bytes, over) ->
                        PickedFile(name, cr.getType(uri) ?: "application/octet-stream", bytes, tooLarge = over)
                    }
                }.getOrNull()
            }
            cb(picked)
        }
    }
    return { launcher.launch(mimes.toTypedArray()) }
}

/** at most [max] + 1 bytes of [input]; the flag: there were more than [max] */
internal fun readAtMost(input: InputStream, max: Int): Pair<ByteArray, Boolean> {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    val cap = max.toLong() + 1
    var total = 0L
    while (total < cap) {
        val n = input.read(buf, 0, minOf(buf.size.toLong(), cap - total).toInt())
        if (n < 0) break
        out.write(buf, 0, n)
        total += n
    }
    return out.toByteArray() to (total > max)
}

@Composable
actual fun QrImage(text: String, modifier: Modifier) {
    val bmp = remember(text) {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 512, 512)
        Bitmap.createBitmap(m.width, m.height, Bitmap.Config.RGB_565).apply {
            for (x in 0 until m.width) for (y in 0 until m.height) setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }.asImageBitmap()
    }
    Image(bmp, contentDescription = "QR", modifier = modifier)
}
