package com.luobi.app.ui.goal

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.luobi.app.R
import com.luobi.app.data.local.LocalPhotoManager
import com.luobi.app.ui.components.chineseWeekdayName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToInt

enum class GoalPosterAspect(
    val id: String,
    val label: String,
    val hint: String,
    val widthPx: Int,
    val heightPx: Int,
    val previewAspectRatio: Float,
) {
    PORTRAIT_3_4("3:4", "3:4 海报", "竖版海报", 1080, 1440, 3f / 4f),
    SQUARE_1_1("1:1", "1:1 方图", "方形卡片", 1080, 1080, 1f),
    WALLPAPER_9_16("9:16", "9:16 壁纸", "手机锁屏激励", 1080, 1920, 9f / 16f),
    ;

    companion object {
        fun fromId(id: String): GoalPosterAspect =
            entries.firstOrNull { it.id == id } ?: PORTRAIT_3_4
    }
}

data class GoalPosterSpec(
    val title: String,
    val targetDate: LocalDate,
    val today: LocalDate,
    val motto: String,
    val bgPhotoRelativePath: String,
    val scrimLevel: Int, // 0 = 清透, 1 = 适中, 2 = 深邃
    val aspect: GoalPosterAspect,
    val showSealWatermark: Boolean = true,
) {
    val daysRemaining: Int
        get() = ChronoUnit.DAYS.between(today, targetDate).coerceAtLeast(0L).toInt()

    val isTodayOrPassed: Boolean
        get() = !targetDate.isAfter(today)

    fun targetDateBadgeLabel(): String {
        val dateStr = targetDate.format(DATE_DOT_FMT)
        return when {
            targetDate == today -> "目标日 $dateStr · 就是今天"
            targetDate.isBefore(today) -> "目标日 $dateStr · 已达成日"
            else -> "目标日  $dateStr"
        }
    }

    companion object {
        private val DATE_DOT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")
    }
}

data class PosterSaveResult(
    val success: Boolean,
    val displayPath: String = "",
    val errorMessage: String? = null,
)

/**
 * 离线倒计时海报渲染与系统相册导出引擎：
 * - 精准动态测高排版，任意长标题/3行寄语/3种画幅均绝不重叠压字
 * - 95% 高品质 JPEG 导出，清晰度高、写入快、保存与分享均抗二次压缩发糊
 * - Android 10+ 通过 MediaStore 直接存入 Pictures/LuoBi 相册，无需敏感存储权限弹窗
 */
object GoalPosterRenderer {
    private const val SHARED_POSTER_DIR = "shared_posters"
    private const val JPEG_EXPORT_QUALITY = 95
    private val fileStampFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun scrimAlphasForLevel(scrimLevel: Int): Triple<Float, Float, Float> = when (scrimLevel.coerceIn(0, 2)) {
        0 -> Triple(0.24f, 0.34f, 0.56f) // 清透
        2 -> Triple(0.46f, 0.62f, 0.80f) // 深邃
        else -> Triple(0.34f, 0.48f, 0.70f) // 适中
    }

    /**
     * 渲染高清倒计时海报并直接保存到手机系统相册（Pictures/LuoBi）。
     */
    suspend fun savePosterToGallery(
        context: Context,
        spec: GoalPosterSpec,
    ): PosterSaveResult = withContext(Dispatchers.IO) {
        val bitmap = try {
            renderPosterBitmap(context, spec)
        } catch (_: OutOfMemoryError) {
            return@withContext PosterSaveResult(false, errorMessage = "手机当前可用内存紧张，请稍后重试")
        } catch (_: Exception) {
            return@withContext PosterSaveResult(false, errorMessage = "生成倒计时海报失败，请重试")
        }

        val nowMillis = System.currentTimeMillis()
        val nowSeconds = nowMillis / 1000L
        val safeTitle = spec.title.trim().replace(Regex("""[\\/:*?"<>|\s]+"""), "").take(12).ifBlank { "目标" }
        val fileName = "落笔倒计时_${safeTitle}_${spec.today.format(fileStampFormatter)}_${nowMillis % 10000}.jpg"

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LuoBi")
                    put(MediaStore.Images.Media.DATE_TAKEN, nowMillis)
                    put(MediaStore.Images.Media.DATE_ADDED, nowSeconds)
                    put(MediaStore.Images.Media.DATE_MODIFIED, nowSeconds)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext PosterSaveResult(false, errorMessage = "未能创建相册文件，请检查存储空间")

                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_EXPORT_QUALITY, out)) {
                            throw IllegalStateException("图片编码失败")
                        }
                        out.flush()
                    } ?: throw IllegalStateException("无法打开相册输出流")

                    val doneValues = ContentValues().apply {
                        put(MediaStore.Images.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, doneValues, null, null)
                    PosterSaveResult(
                        success = true,
                        displayPath = "手机相册 / Pictures / LuoBi",
                    )
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    PosterSaveResult(false, errorMessage = e.message ?: "保存相册失败")
                }
            } else {
                @Suppress("DEPRECATION")
                val picRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val outDir = File(picRoot, "LuoBi").apply { if (!exists()) mkdirs() }
                val outFile = File(outDir, fileName)
                FileOutputStream(outFile).use { fos ->
                    val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_EXPORT_QUALITY, fos)
                    if (!ok) throw IllegalStateException("图片编码写入失败")
                    fos.flush()
                }
                MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), arrayOf("image/jpeg"), null)
                PosterSaveResult(
                    success = true,
                    displayPath = "手机相册 / Pictures / LuoBi",
                )
            }
        } catch (_: SecurityException) {
            PosterSaveResult(false, errorMessage = "系统未授予相册写入权限，可点击右侧「分享」发送或保存")
        } catch (_: Exception) {
            PosterSaveResult(false, errorMessage = "保存到相册失败，请检查可用存储空间")
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * 渲染高清海报至缓存并通过系统分享面板发出（支持分享好友或存图）。
     */
    suspend fun sharePosterImage(
        context: Context,
        spec: GoalPosterSpec,
    ): Boolean = withContext(Dispatchers.IO) {
        val bitmap = try {
            renderPosterBitmap(context, spec)
        } catch (_: Throwable) {
            return@withContext false
        }
        try {
            val dir = File(context.cacheDir, SHARED_POSTER_DIR).apply {
                if (!exists()) mkdirs()
                listFiles()?.forEach { old ->
                    if (System.currentTimeMillis() - old.lastModified() > 10 * 60_000L) old.delete()
                }
            }
            val outFile = File(dir, "luobi_goal_poster_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                val ok = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_EXPORT_QUALITY, fos)
                if (!ok) return@withContext false
                fos.flush()
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "分享倒计时海报").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * 核心高清画布渲染（基于精确测高的防重叠流式布局）：
     * - CenterCrop 背景图 + 渐变遮罩 / 暖宣纸框
     * - 动态测算顶部日期、中央标题+大数字+目标日胶囊、底部寄语与右下角朱砂「落笔」印之间的安全间距，绝不压字
     */
    fun renderPosterBitmap(context: Context, spec: GoalPosterSpec): Bitmap {
        val w = spec.aspect.widthPx
        val h = spec.aspect.heightPx
        // 先采样解码背景，再创建目标高清画布，减少峰值内存占用；异常路径规范回收 Bitmap
        val bgBitmap = loadBackgroundBitmapSafe(context, spec.bgPhotoRelativePath, w, h)
        val bmp = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (t: Throwable) {
            bgBitmap?.recycle()
            throw t
        }
        try {
            val canvas = Canvas(bmp)
            val hasPhoto = bgBitmap != null

            if (bgBitmap != null) {
                try {
                    drawCenterCroppedBitmap(canvas, bgBitmap, w.toFloat(), h.toFloat())
                } finally {
                    bgBitmap.recycle()
                }

                val (topA, midA, botA) = scrimAlphasForLevel(spec.scrimLevel)
                val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        0f,
                        h.toFloat(),
                        intArrayOf(
                            Color.argb((topA * 255).roundToInt(), 20, 18, 15),
                            Color.argb((midA * 255).roundToInt(), 22, 19, 16),
                            Color.argb((botA * 255).roundToInt(), 16, 14, 11),
                        ),
                        floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrimPaint)

            val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(65, 255, 253, 249)
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
            }
            canvas.drawRoundRect(
                RectF(44f, 44f, w - 44f, h - 44f),
                28f,
                28f,
                framePaint,
            )
        } else {
            canvas.drawColor(Color.parseColor("#F7F3EB"))
            val innerCardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFFDF9")
                style = Paint.Style.FILL
            }
            val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E3DACB")
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val innerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#EFE8DA")
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            val cardRect = RectF(54f, 54f, w - 54f, h - 54f)
            canvas.drawRoundRect(cardRect, 36f, 36f, innerCardPaint)
            canvas.drawRoundRect(cardRect, 36f, 36f, outerBorderPaint)
            canvas.drawRoundRect(
                RectF(72f, 72f, w - 72f, h - 72f),
                26f,
                26f,
                innerBorderPaint,
            )
        }

        val primaryTextColor = if (hasPhoto) Color.parseColor("#FFFDF9") else Color.parseColor("#28231D")
        val secondaryTextColor = if (hasPhoto) Color.argb(224, 244, 238, 228) else Color.parseColor("#786D61")
        val subtleLineColor = if (hasPhoto) Color.argb(95, 255, 253, 249) else Color.parseColor("#E3DACB")
        val numberColor = if (hasPhoto) Color.parseColor("#FFFDF9") else Color.parseColor("#B8523A")
        val pillBgColor = if (hasPhoto) Color.argb(92, 20, 18, 15) else Color.parseColor("#F4ECE8")
        val pillTextColor = if (hasPhoto) Color.parseColor("#FFFDF9") else Color.parseColor("#B8523A")

        val padX = 110f
        val contentWidth = (w - padX * 2).roundToInt()

        // 1. 顶部日期与装饰短线
        val topDateY = when (spec.aspect) {
            GoalPosterAspect.SQUARE_1_1 -> 138f
            GoalPosterAspect.PORTRAIT_3_4 -> 182f
            GoalPosterAspect.WALLPAPER_9_16 -> 270f
        }
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryTextColor
            textSize = 33f
            letterSpacing = 0.08f
            textAlign = Paint.Align.CENTER
        }
        val todayText = "${spec.today.year}年${spec.today.monthValue}月${spec.today.dayOfMonth}日 · ${chineseWeekdayName(spec.today.dayOfWeek)}"
        canvas.drawText(todayText, w / 2f, topDateY, datePaint)

        val lineY = topDateY + 32f
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = subtleLineColor
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(w / 2f - 70f, lineY, w / 2f + 70f, lineY, linePaint)
        val topSafeBottomY = lineY + 34f

        // 2. 先测算右下角印章与底部寄语占高，锁定底部安全顶边（绝不与水印重叠）
        val sealSize = 72f
        val sealMarginRight = 96f
        val sealMarginBottom = 86f
        val sealTopY = h - sealMarginBottom - sealSize
        val bottomReservedTopY = if (spec.showSealWatermark) sealTopY - 34f else h - 110f

        val cleanMotto = spec.motto.trim().ifBlank { "静水流深，一日一进" }
        val mottoFontSize = if (spec.aspect == GoalPosterAspect.SQUARE_1_1) 36f else 40f
        val mottoPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            textSize = mottoFontSize
            letterSpacing = 0.04f
            if (hasPhoto) setShadowLayer(10f, 0f, 2f, Color.argb(125, 0, 0, 0))
        }
        val mottoQuote = "「 $cleanMotto 」"
        val mottoLayout = StaticLayout.Builder
            .obtain(mottoQuote, 0, mottoQuote.length, mottoPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(12f, 1f)
            .setMaxLines(3)
            .build()

        val mottoExtraLift = when (spec.aspect) {
            GoalPosterAspect.SQUARE_1_1 -> 12f
            GoalPosterAspect.PORTRAIT_3_4 -> 42f
            GoalPosterAspect.WALLPAPER_9_16 -> 115f
        }
        val mottoTopY = (bottomReservedTopY - mottoLayout.height - mottoExtraLift).coerceAtLeast(topSafeBottomY + 260f)

        // 3. 测算中央核心区（标题 + 大倒计时数字 + 目标日胶囊），在安全区中严格垂直居中
        val cleanTitle = spec.title.trim().ifBlank { "我的长期目标" }
        val titleTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            textSize = if (spec.aspect == GoalPosterAspect.SQUARE_1_1) 46f else 52f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (hasPhoto) setShadowLayer(12f, 0f, 3f, Color.argb(120, 0, 0, 0))
        }
        val titleLineText = "距离  $cleanTitle  还有"
        val titleLayout = StaticLayout.Builder
            .obtain(titleLineText, 0, titleLineText.length, titleTextPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(8f, 1f)
            .setMaxLines(2)
            .build()

        val daysStr = spec.daysRemaining.toString()
        val numSize = when {
            daysStr.length >= 4 -> if (spec.aspect == GoalPosterAspect.SQUARE_1_1) 156f else 176f
            daysStr.length == 3 -> if (spec.aspect == GoalPosterAspect.SQUARE_1_1) 184f else 212f
            else -> if (spec.aspect == GoalPosterAspect.SQUARE_1_1) 202f else 234f
        }
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = numberColor
            textSize = numSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (hasPhoto) setShadowLayer(18f, 0f, 6f, Color.argb(135, 0, 0, 0))
        }
        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondaryTextColor
            textSize = if (spec.aspect == GoalPosterAspect.SQUARE_1_1) 42f else 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            if (hasPhoto) setShadowLayer(10f, 0f, 3f, Color.argb(115, 0, 0, 0))
        }

        val numVisualHeight = numSize * 0.78f
        val gapTitleToNum = 34f
        val gapNumToPill = 42f
        val pillH = 60f
        val centerBlockHeight = titleLayout.height + gapTitleToNum + numVisualHeight + gapNumToPill + pillH
        val availableCenterZone = (mottoTopY - 36f - topSafeBottomY).coerceAtLeast(centerBlockHeight)
        val centerStartY = topSafeBottomY + (availableCenterZone - centerBlockHeight) / 2f

        // 绘制标题
        canvas.save()
        canvas.translate(padX, centerStartY)
        titleLayout.draw(canvas)
        canvas.restore()

        // 绘制大数字 + 「天」
        val numWidth = numPaint.measureText(daysStr)
        val unitGap = 18f
        val unitWidth = unitPaint.measureText("天")
        val totalNumRowW = numWidth + unitGap + unitWidth
        val numStartX = (w - totalNumRowW) / 2f
        val numBaselineY = centerStartY + titleLayout.height + gapTitleToNum + numVisualHeight

        canvas.drawText(daysStr, numStartX, numBaselineY, numPaint)
        canvas.drawText("天", numStartX + numWidth + unitGap, numBaselineY - 12f, unitPaint)

        // 绘制目标日胶囊
        val targetLabel = spec.targetDateBadgeLabel()
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillBgColor }
        val pillStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (hasPhoto) Color.argb(95, 255, 253, 249) else Color.argb(90, 184, 82, 58)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pillTextColor
            textSize = 30f
            letterSpacing = 0.05f
            textAlign = Paint.Align.CENTER
        }
        val pillTextW = pillTextPaint.measureText(targetLabel)
        val pillW = (pillTextW + 64f).coerceAtMost(w - 120f)
        val pillTop = numBaselineY + gapNumToPill
        val pillRect = RectF((w - pillW) / 2f, pillTop, (w + pillW) / 2f, pillTop + pillH)
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillPaint)
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillStroke)
        val fm = pillTextPaint.fontMetrics
        val pillTextY = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(targetLabel, w / 2f, pillTextY, pillTextPaint)

        // 绘制底部自勉寄语
        canvas.save()
        canvas.translate(padX, mottoTopY)
        mottoLayout.draw(canvas)
        canvas.restore()

        // 4. 可选右下角雅致朱砂方印「落 / 笔」（与实时预览 100% 一致）
        if (spec.showSealWatermark) {
            val sealRect = RectF(
                w - sealMarginRight - sealSize,
                sealTopY,
                w - sealMarginRight,
                sealTopY + sealSize,
            )
            val sealBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (hasPhoto) 220 else 238, 184, 82, 58)
            }
            canvas.drawRoundRect(sealRect, 14f, 14f, sealBg)

            val sealInnerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(180, 255, 253, 249)
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRoundRect(
                RectF(sealRect.left + 6f, sealRect.top + 6f, sealRect.right - 6f, sealRect.bottom - 6f),
                9f,
                9f,
                sealInnerBorder,
            )

            val sealCharPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FFFDF9")
                textSize = 23f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("落", sealRect.centerX(), sealRect.centerY() - 5f, sealCharPaint)
            canvas.drawText("笔", sealRect.centerX(), sealRect.centerY() + 21f, sealCharPaint)

            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = secondaryTextColor
                textSize = 24f
                letterSpacing = 0.08f
                textAlign = Paint.Align.RIGHT
            }
            canvas.drawText(
                "落笔 · 离线书房",
                sealRect.left - 18f,
                sealRect.centerY() + 9f,
                brandPaint,
            )
            }

            return bmp
        } catch (t: Throwable) {
            bmp.recycle()
            throw t
        }
    }

    private fun loadBackgroundBitmapSafe(
        context: Context,
        relativePath: String,
        reqWidth: Int,
        reqHeight: Int,
    ): Bitmap? {
        if (relativePath.isNotBlank()) {
            val file = LocalPhotoManager.resolveFile(context, relativePath)
            if (file.exists()) {
                val custom = decodeFileSampled(file.absolutePath, reqWidth, reqHeight)
                if (custom != null) return custom
            }
        }
        return decodeDefaultGoalBackground(context, reqWidth, reqHeight)
    }

    private fun computeSafeInSampleSize(outW: Int, outH: Int, reqW: Int, reqH: Int): Int {
        var inSample = 1
        val maxTargetLongEdge = max(reqW, reqH) * 2
        while (
            (outW / (inSample * 2) >= reqW && outH / (inSample * 2) >= reqH) ||
            max(outW, outH) / inSample > maxTargetLongEdge
        ) {
            inSample *= 2
        }
        return inSample
    }

    private fun decodeFileSampled(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
        var inSample = 1
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            inSample = computeSafeInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, opts)
        } catch (_: OutOfMemoryError) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = (inSample * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(path, opts)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeDefaultGoalBackground(context: Context, reqWidth: Int, reqHeight: Int): Bitmap? {
        var inSample = 1
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, R.drawable.bg_goal_default, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            inSample = computeSafeInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = inSample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(context.resources, R.drawable.bg_goal_default, opts)
        } catch (_: OutOfMemoryError) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = (inSample * 2).coerceAtLeast(2)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeResource(context.resources, R.drawable.bg_goal_default, opts)
            } catch (_: Throwable) {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun drawCenterCroppedBitmap(canvas: Canvas, src: Bitmap, dstW: Float, dstH: Float) {
        val scale = max(dstW / src.width.toFloat(), dstH / src.height.toFloat())
        val dx = (dstW - src.width * scale) / 2f
        val dy = (dstH - src.height * scale) / 2f
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(dx, dy)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, matrix, paint)
    }
}
