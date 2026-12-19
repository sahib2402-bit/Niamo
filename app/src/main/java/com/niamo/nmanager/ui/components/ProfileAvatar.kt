package com.niamo.nmanager.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object ProfileImageStorage {
    private const val MAX_DIM_PX = 512

    fun saveFromUri(context: Context, uri: Uri): Result<String> = runCatching {
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not read selected image.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Selected file is not a valid image." }

        var sample = 1
        while (bounds.outWidth / sample > MAX_DIM_PX * 2 || bounds.outHeight / sample > MAX_DIM_PX * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts)
            ?: error("Unable to decode image.")
        val scale = (MAX_DIM_PX.toFloat() / maxOf(decoded.width, decoded.height)).coerceAtMost(1f)
        val outBmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).toInt().coerceAtLeast(1),
                (decoded.height * scale).toInt().coerceAtLeast(1),
                true
            ).also { if (it != decoded) decoded.recycle() }
        } else decoded

        val dir = File(context.filesDir, "profile").apply { mkdirs() }
        val target = File(dir, "profile_logo_${System.currentTimeMillis()}.png")
        // Clean previous copies
        dir.listFiles()?.forEach { old -> if (old != target) old.delete() }
        FileOutputStream(target).use { fos ->
            outBmp.compress(Bitmap.CompressFormat.PNG, 92, fos)
        }
        outBmp.recycle()
        target.absolutePath
    }

    fun clearSavedLogo(context: Context) {
        val dir = File(context.filesDir, "profile")
        dir.listFiles()?.forEach { it.delete() }
    }
}

@Composable
fun ProfileAvatarImage(
    profileLogoPath: String,
    fallbackLogoId: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val bmp by produceState<Bitmap?>(initialValue = null, profileLogoPath) {
        value = withContext(Dispatchers.IO) {
            if (profileLogoPath.isBlank()) null
            else runCatching {
                val f = File(profileLogoPath)
                if (f.exists() && f.isFile) BitmapFactory.decodeFile(f.absolutePath) else null
            }.getOrNull()
        }
    }
    val framed = modifier
        .clip(CircleShape)
        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), CircleShape)

    if (bmp != null) {
        Image(
            bitmap = bmp!!.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = framed
        )
    } else {
        NManagerLogoImage(
            logoId = fallbackLogoId,
            contentDescription = contentDescription,
            modifier = framed
        )
    }
}
