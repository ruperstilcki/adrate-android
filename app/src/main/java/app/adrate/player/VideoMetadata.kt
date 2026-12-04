package app.adrate.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream

/** What the admin editor learns from a picked video file (SPEC §11.2). */
class VideoMetadata(
    val durationMs: Long,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Long,
    val mimeType: String?,
    val hasVideo: Boolean,
    val thumbnailJpeg: ByteArray,
) {
    companion object {
        /** Reads duration, size and a thumbnail frame; null when the file is not a readable video. */
        fun read(context: Context, uri: Uri): VideoMetadata? {
            val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
            } ?: -1L
            val mmr = MediaMetadataRetriever()
            return try {
                mmr.setDataSource(context, uri)
                val duration = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val rotation = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                var width = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                var height = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                if (rotation == 90 || rotation == 270) width = height.also { height = width }
                val hasVideo = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
                val mime = context.contentResolver.getType(uri) ?: mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                val frameAtUs = minOf(1_000_000L, duration * 500) // 1 s in, or the middle of a very short clip
                val frame: Bitmap? = if (Build.VERSION.SDK_INT >= 27) {
                    mmr.getScaledFrameAtTime(frameAtUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 720, 720)
                } else {
                    mmr.getFrameAtTime(frameAtUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                val jpeg = frame?.let { bmp ->
                    ByteArrayOutputStream().use { out ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
                        out.toByteArray()
                    }
                } ?: return null
                VideoMetadata(duration, width, height, size, mime, hasVideo, jpeg)
            } catch (e: RuntimeException) {
                null
            } finally {
                mmr.release()
            }
        }
    }
}

/** Rules for uploaded ads (SPEC §11.2); pure, so they are unit-tested. */
object UploadValidator {
    const val MIN_DURATION_MS = 5_000L
    const val MAX_DURATION_MS = 120_000L
    const val MAX_BYTES = 50L * 1024 * 1024
    const val WARN_BYTES = 20L * 1024 * 1024

    enum class Problem { NOT_MP4, NO_VIDEO, TOO_SHORT, TOO_LONG, TOO_BIG }

    data class Result(val problems: List<Problem>, val largeFileWarning: Boolean) {
        val ok: Boolean get() = problems.isEmpty()
    }

    fun check(mimeType: String?, hasVideo: Boolean, durationMs: Long, sizeBytes: Long): Result {
        val problems = buildList {
            if (mimeType != null && mimeType != "video/mp4") add(Problem.NOT_MP4)
            if (!hasVideo) add(Problem.NO_VIDEO)
            if (durationMs < MIN_DURATION_MS) add(Problem.TOO_SHORT)
            if (durationMs > MAX_DURATION_MS) add(Problem.TOO_LONG)
            if (sizeBytes > MAX_BYTES) add(Problem.TOO_BIG)
        }
        return Result(problems, largeFileWarning = sizeBytes > WARN_BYTES && sizeBytes <= MAX_BYTES)
    }
}
