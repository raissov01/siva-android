package kz.siva.app.feature.quiz

import androidx.compose.ui.graphics.ImageBitmap
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

/** JPEG bytes (the server re-encodes every quiz image to JPEG) → a bitmap; null when undecodable */
@OptIn(ExperimentalResourceApi::class)
internal fun decodeImage(bytes: ByteArray): ImageBitmap? = runCatching { bytes.decodeToImageBitmap() }.getOrNull()
