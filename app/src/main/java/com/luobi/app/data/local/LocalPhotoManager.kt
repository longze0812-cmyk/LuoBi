package com.luobi.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Android 15 友好的 App 私有照片管理器：
 * - 支持从系统 Photo Picker URI 或 FileProvider 相机临时文件导入
 * - 自动读取 EXIF 方向校正 + 等比缩放至长边 <= 1440px + JPEG 82 压缩落盘
 * - 统一存放在 context.filesDir/luobi_photos/（同时涵盖待办照片与待解卡点照片，供阶段 4 .zip 一键备份/恢复整体打包还原）
 */
object LocalPhotoManager {
    const val PHOTO_DIR_NAME = "luobi_photos"
    private const val CAMERA_TMP_DIR_NAME = "camera_tmp"
    private const val MAX_LONG_EDGE_PX = 1440
    private const val JPEG_QUALITY = 82

    fun photosDir(context: Context): File {
        val dir = File(context.filesDir, PHOTO_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun resolveFile(context: Context, relativePath: String): File {
        return File(context.filesDir, relativePath)
    }

    fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    /**
     * 为系统相机创建 FileProvider 临时输出文件及安全 content:// Uri。
     */
    fun createTempCameraCapture(context: Context): Pair<File, Uri> {
        val cacheDir = File(context.cacheDir, CAMERA_TMP_DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
        val file = File(cacheDir, "cap_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
        return file to uri
    }

    /**
     * 从相册 Photo Picker URI 或相机临时 URI 导入并等比压缩、EXIF 旋转校正后落盘至私有目录。
     */
    suspend fun importAndCompressUri(context: Context, sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver

            // 1. 读取 EXIF 方向（API 24+ 原生支持 InputStream，无需额外依赖）
            val orientation = resolver.openInputStream(sourceUri)?.use { input ->
                try {
                    ExifInterface(input).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                } catch (_: Exception) {
                    ExifInterface.ORIENTATION_NORMAL
                }
            } ?: ExifInterface.ORIENTATION_NORMAL

            // 2. 第一遍仅读取宽高，计算采样率避免原图 OOM
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(sourceUri)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_LONG_EDGE_PX)

            // 3. 第二遍解码采样后的位图（超大 50MP+ 照片若遇低内存自动降档重试，绝不 OOM 闪退）
            val decoded = try {
                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                resolver.openInputStream(sourceUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, decodeOptions)
                }
            } catch (_: OutOfMemoryError) {
                val fallbackOptions = BitmapFactory.Options().apply {
                    inSampleSize = (sampleSize * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                resolver.openInputStream(sourceUri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, fallbackOptions)
                }
            } ?: return@withContext null

            // 4. 精确等比缩放到长边 <= 1440px 并应用 EXIF 旋转矩阵
            val finalBitmap = try {
                transformBitmap(decoded, orientation, MAX_LONG_EDGE_PX)
            } catch (_: OutOfMemoryError) {
                decoded
            }
            if (finalBitmap !== decoded) {
                decoded.recycle()
            }

            // 5. 写入 App 私有目录
            val relativePath = saveBitmapToPrivateStorage(context, finalBitmap)
            finalBitmap.recycle()
            relativePath
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    fun saveBitmapToPrivateStorage(context: Context, bitmap: Bitmap): String {
        val dir = photosDir(context)
        val fileName = "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
            fos.flush()
        }
        return "$PHOTO_DIR_NAME/$fileName"
    }

    fun deleteFileQuietly(context: Context, relativePath: String) {
        if (relativePath.isBlank()) return
        try {
            val file = resolveFile(context, relativePath)
            val basePrefix = photosDir(context).canonicalPath + File.separator
            if (file.exists() && file.canonicalPath.startsWith(basePrefix)) {
                file.delete()
            }
        } catch (_: Exception) {
            // 忽略文件系统异常，后续由孤立文件清理兜底
        }
    }

    fun deleteTempCameraFile(file: File?) {
        try {
            file?.delete()
        } catch (_: Exception) {
        }
    }

    /**
     * 清理所有未被数据库引用且不在撤销保护期内的孤立图片文件。
     */
    suspend fun pruneOrphanFiles(
        context: Context,
        referencedPaths: Set<String>,
        protectedPaths: Set<String> = emptySet(),
    ) = withContext(Dispatchers.IO) {
        val dir = photosDir(context)
        val keep = referencedPaths + protectedPaths
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val rel = "$PHOTO_DIR_NAME/${file.name}"
                if (rel !in keep) {
                    file.delete()
                }
            }
        }
    }

    /**
     * 一键清空：彻底清空私有照片目录与相机缓存目录，确保 0 残留。
     */
    suspend fun clearAllPhotoFiles(context: Context) = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.filesDir, PHOTO_DIR_NAME)
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.deleteRecursively() }
            }
            val tmpDir = File(context.cacheDir, CAMERA_TMP_DIR_NAME)
            if (tmpDir.exists()) {
                tmpDir.listFiles()?.forEach { it.deleteRecursively() }
            }
        } catch (_: Exception) {
        }
    }

    private fun computeInSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var inSampleSize = 1
        var longEdge = max(width, height)
        while (longEdge / 2 >= maxEdge) {
            inSampleSize *= 2
            longEdge /= 2
        }
        return inSampleSize
    }

    private fun transformBitmap(source: Bitmap, orientation: Int, maxEdge: Int): Bitmap {
        val longEdge = max(source.width, source.height)
        val scale = if (longEdge > maxEdge) maxEdge.toFloat() / longEdge.toFloat() else 1f
        val matrix = Matrix()
        if (scale < 1f) {
            matrix.postScale(scale, scale)
        }
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        if (matrix.isIdentity) {
            return if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    source,
                    (source.width * scale).roundToInt().coerceAtLeast(1),
                    (source.height * scale).roundToInt().coerceAtLeast(1),
                    true,
                )
            } else {
                source
            }
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }
}
