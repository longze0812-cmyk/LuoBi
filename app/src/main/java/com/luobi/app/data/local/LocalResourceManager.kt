package com.luobi.app.data.local

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ImportedResourceFile(
    val relativePath: String,
    val originalFileName: String,
    val fileSizeBytes: Long,
    val resolvedType: String, // "pdf" or "word"
)

data class DocxParagraph(
    val text: String,
    val isHeading: Boolean = false,
)

data class DocxPreviewResult(
    val isLegacyDoc: Boolean = false,
    val paragraphs: List<DocxParagraph> = emptyList(),
    val charCount: Int = 0,
    val isTruncated: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * App 私有资料文档管理器（PDF / Word）：
 * - 统一存放在 context.filesDir/luobi_resources/，纳入 .zip 一键备份/恢复
 * - 通过 FileProvider 安全唤起外部软件（WPS / Word / PDF 阅读器）
 * - 纯本地无第三方重型库解析 .docx 轻量正文预览
 */
object LocalResourceManager {
    const val RESOURCE_DIR_NAME = "luobi_resources"
    private const val MAX_DOCX_XML_BYTES = 2 * 1024 * 1024 // 2MB 防异常大包
    private const val MAX_PREVIEW_PARAGRAPHS = 400

    fun resourcesDir(context: Context): File {
        val dir = File(context.filesDir, RESOURCE_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun resolveFile(context: Context, relativePath: String): File {
        return File(context.filesDir, relativePath)
    }

    fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    suspend fun importDocumentUri(
        context: Context,
        uri: Uri,
        expectedType: String, // "pdf" or "word"
    ): ImportedResourceFile? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var displayName = ""
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) displayName = c.getString(idx).orEmpty()
                }
            }
            val mime = resolver.getType(uri).orEmpty().lowercase()
            val ext = when {
                displayName.lowercase().endsWith(".pdf") || mime == "application/pdf" -> "pdf"
                displayName.lowercase().endsWith(".docx") ||
                    mime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
                displayName.lowercase().endsWith(".doc") || mime == "application/msword" -> "doc"
                expectedType == "pdf" -> "pdf"
                else -> "docx"
            }
            val resolvedType = if (ext == "pdf") "pdf" else "word"
            val cleanOrigName = displayName.ifBlank {
                if (ext == "pdf") "导入文档.pdf" else "导入文档.$ext"
            }

            val dir = resourcesDir(context)
            val safeFileName = "res_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext"
            val outFile = File(dir, safeFileName)

            val copiedBytes = resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null

            if (copiedBytes <= 0L) {
                outFile.delete()
                return@withContext null
            }

            ImportedResourceFile(
                relativePath = "$RESOURCE_DIR_NAME/$safeFileName",
                originalFileName = cleanOrigName,
                fileSizeBytes = outFile.length(),
                resolvedType = resolvedType,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun mimeTypeForFile(relativePath: String, type: String): String {
        val lower = relativePath.lowercase()
        return when {
            type == "pdf" || lower.endsWith(".pdf") -> "application/pdf"
            lower.endsWith(".doc") -> "application/msword"
            else -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        }
    }

    fun openWithExternalApp(
        context: Context,
        relativePath: String,
        type: String,
        chooserTitle: String = "选择外部软件打开",
    ): Boolean {
        return try {
            val file = resolveFile(context, relativePath)
            if (!file.exists()) return false
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
            val mime = mimeTypeForFile(relativePath, type)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val handlers = context.packageManager.queryIntentActivities(
                viewIntent,
                PackageManager.MATCH_DEFAULT_ONLY,
            )
            if (handlers.isEmpty()) return false
            val chooser = Intent.createChooser(viewIntent, chooserTitle).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun openUrlInBrowser(context: Context, rawUrl: String): Boolean {
        val normalized = normalizeWebUrl(rawUrl)
        if (normalized.isBlank()) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun normalizeWebUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
    }

    fun extractHostDisplay(rawUrl: String): String {
        return try {
            val host = Uri.parse(normalizeWebUrl(rawUrl)).host.orEmpty()
            host.removePrefix("www.").ifBlank { rawUrl.trim() }
        } catch (_: Exception) {
            rawUrl.trim()
        }
    }

    /**
     * 纯本地轻量提取 .docx 正文（解析 word/document.xml）；对旧版 .doc 返回友好提示。
     */
    suspend fun extractDocxPreview(context: Context, relativePath: String): DocxPreviewResult =
        withContext(Dispatchers.IO) {
            val file = resolveFile(context, relativePath)
            if (!file.exists()) {
                return@withContext DocxPreviewResult(errorMessage = "未找到本地文档文件，可能已被移除。")
            }
            if (relativePath.lowercase().endsWith(".doc") && !isZipFile(file)) {
                return@withContext DocxPreviewResult(isLegacyDoc = true)
            }
            if (!isZipFile(file)) {
                return@withContext DocxPreviewResult(isLegacyDoc = true)
            }

            try {
                val paragraphs = mutableListOf<DocxParagraph>()
                var truncated = false
                var foundDocumentXml = false

                ZipInputStream(FileInputStream(file)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "word/document.xml") {
                            foundDocumentXml = true
                            // 流式解析，避免 >2MB 的 .docx 在硬截断后破坏 XML 结构导致解析报错
                            val boundedInput = object : java.io.InputStream() {
                                private var remaining = MAX_DOCX_XML_BYTES
                                var limitReached = false
                                override fun read(): Int {
                                    if (remaining <= 0) {
                                        limitReached = true
                                        return -1
                                    }
                                    val b = zis.read()
                                    if (b >= 0) remaining--
                                    return b
                                }
                                override fun read(b: ByteArray, off: Int, len: Int): Int {
                                    if (remaining <= 0) {
                                        limitReached = true
                                        return -1
                                    }
                                    val toRead = minOf(len, remaining)
                                    val n = zis.read(b, off, toRead)
                                    if (n > 0) remaining -= n
                                    return n
                                }
                            }
                            val parser = Xml.newPullParser()
                            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                            parser.setInput(boundedInput, "UTF-8")

                            var inParagraph = false
                            var isHeading = false
                            val currentPara = StringBuilder()

                            try {
                                var event = parser.eventType
                                while (event != XmlPullParser.END_DOCUMENT) {
                                    when (event) {
                                        XmlPullParser.START_TAG -> {
                                            val tag = parser.name
                                            when (tag) {
                                                "w:p", "p" -> {
                                                    inParagraph = true
                                                    isHeading = false
                                                    currentPara.setLength(0)
                                                }
                                                "w:pStyle", "pStyle" -> {
                                                    if (inParagraph) {
                                                        val styleVal = parser.getAttributeValue(null, "w:val")
                                                            ?: parser.getAttributeValue(null, "val")
                                                            ?: ""
                                                        if (styleVal.contains("Heading", ignoreCase = true) ||
                                                            styleVal.contains("Title", ignoreCase = true) ||
                                                            styleVal.contains("标题")
                                                        ) {
                                                            isHeading = true
                                                        }
                                                    }
                                                }
                                                "w:t", "t" -> {
                                                    if (inParagraph) {
                                                        currentPara.append(parser.nextText())
                                                    }
                                                }
                                                "w:tab", "tab" -> {
                                                    if (inParagraph) currentPara.append("    ")
                                                }
                                                "w:br", "br", "w:cr", "cr" -> {
                                                    if (inParagraph) currentPara.append("\n")
                                                }
                                            }
                                        }
                                        XmlPullParser.END_TAG -> {
                                            val tag = parser.name
                                            if ((tag == "w:p" || tag == "p") && inParagraph) {
                                                val line = currentPara.toString().trim()
                                                if (line.isNotEmpty()) {
                                                    if (paragraphs.size >= MAX_PREVIEW_PARAGRAPHS) {
                                                        truncated = true
                                                        break
                                                    }
                                                    paragraphs += DocxParagraph(text = line, isHeading = isHeading)
                                                }
                                                inParagraph = false
                                            }
                                        }
                                    }
                                    event = parser.next()
                                }
                            } catch (e: Exception) {
                                if (boundedInput.limitReached && paragraphs.isNotEmpty()) {
                                    truncated = true
                                } else {
                                    throw e
                                }
                            }
                            if (boundedInput.limitReached) truncated = true
                            break
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                if (!foundDocumentXml) {
                    return@withContext DocxPreviewResult(errorMessage = "文档内未发现标准正文结构，建议使用外部软件打开。")
                }

                val totalChars = paragraphs.sumOf { it.text.length }
                DocxPreviewResult(
                    isLegacyDoc = false,
                    paragraphs = paragraphs,
                    charCount = totalChars,
                    isTruncated = truncated,
                )
            } catch (_: Exception) {
                DocxPreviewResult(errorMessage = "轻量正文提取未能解析此文档，请点击下方用外部软件打开完整查看。")
            }
        }

    private fun isZipFile(file: File): Boolean {
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                val n = fis.read(header)
                n == 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
            }
        } catch (_: Exception) {
            false
        }
    }

    fun deleteFileQuietly(context: Context, relativePath: String) {
        if (relativePath.isBlank()) return
        try {
            val file = resolveFile(context, relativePath)
            val basePrefix = resourcesDir(context).canonicalPath + File.separator
            if (file.exists() && file.canonicalPath.startsWith(basePrefix)) {
                file.delete()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun pruneOrphanResourceFiles(
        context: Context,
        referencedPaths: Set<String>,
    ): Long = withContext(Dispatchers.IO) {
        var freedBytes = 0L
        val dir = resourcesDir(context)
        dir.listFiles()?.forEach { file ->
            if (file.isFile) {
                val rel = "$RESOURCE_DIR_NAME/${file.name}"
                if (rel !in referencedPaths) {
                    val len = file.length()
                    if (file.delete()) freedBytes += len
                }
            }
        }
        freedBytes
    }

    suspend fun clearAllResourceFiles(context: Context) = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.filesDir, RESOURCE_DIR_NAME)
            if (dir.exists()) {
                dir.listFiles()?.forEach { it.deleteRecursively() }
            }
        } catch (_: Exception) {
        }
    }

    fun formatFileSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "${safe} B"
            safe < 1024L * 1024L -> String.format("%.1f KB", safe / 1024.0)
            else -> String.format("%.2f MB", safe / (1024.0 * 1024.0))
        }
    }
}

/**
 * 离线演示资料生成器：
 * - 生成 1 份真实多页（3页）暖纸风高数讲义 PDF（Android 原生 PdfDocument）
 * - 生成 1 份真实合法的 .docx 复习提纲文档（标准 OpenXML Zip）
 */
object DemoResourceGenerator {

    fun generateDemoMathPdf(context: Context): ImportedResourceFile {
        val dir = LocalResourceManager.resourcesDir(context)
        val fileName = "demo_math_polar_guide.pdf"
        val outFile = File(dir, fileName)

        val document = PdfDocument()
        try {
            val pageWidth = 595
            val pageHeight = 842

            val pagesContent = listOf(
                Triple(
                    "高等数学 · 二重积分极坐标速查讲义",
                    "第一页 · 适用场景与极坐标换元公式",
                    listOf(
                        "一、何时优先采用极坐标计算二重积分？",
                        "1. 积分区域 D 为圆域、扇形、圆环或偏心圆（如 x² + y² ≤ 2ax）。",
                        "2. 被积函数中含有 x² + y²、y/x 或 √(x² + y²) 结构。",
                        "",
                        "二、核心换元公式（务必牢记雅可比行列式 r）",
                        "  x = r·cosθ，y = r·sinθ，dx dy = r dr dθ",
                        "  ∬_D f(x, y) dx dy = ∫_α^β dθ ∫_{r1(θ)}^{r2(θ)} f(r·cosθ, r·sinθ) · r dr",
                        "",
                        "三、极点位置三类典型定限口诀",
                        "• 极点在区域内部：θ ∈ [0, 2π]，r 从 0 到边界曲线 r(θ)。",
                        "• 极点在区域边界：画出切线确定 θ 范围（偏心圆常见 [-π/2, π/2]）。",
                        "• 极点在区域外部：射线穿入下限 r1(θ)，穿出上限 r2(θ)。",
                    ),
                ),
                Triple(
                    "高等数学 · 偏心圆经典错题拆解",
                    "第二页 · 典型例题与避坑清单",
                    listOf(
                        "例题：计算 I = ∬_D √(x² + y²) dx dy，其中 D: x² + y² ≤ 2x。",
                        "",
                        "【标准解法】",
                        "1. 将边界方程化为极坐标：r² = 2r·cosθ ⇒ r = 2cosθ。",
                        "2. 圆心在 (1, 0)，半径为 1，整圆位于 y 轴右侧 ⇒ θ ∈ [-π/2, π/2]。",
                        "3. 由对称性化简为 2 倍上半区域 θ ∈ [0, π/2]：",
                        "   I = 2 ∫_0^{π/2} dθ ∫_0^{2cosθ} r · r dr",
                        "     = 2 ∫_0^{π/2} [ (1/3) · 8 cos³θ ] dθ",
                        "     = (16/3) · (2/3) = 32 / 9。",
                        "",
                        "【高频失分点复盘】",
                        "× 误把上限写成常数 2（混淆圆心在原点的圆）。",
                        "× 忘记乘雅可比行列式 r，导致少一次幂。",
                        "× 忽略 y=0 轴对称性时，直接套 [0, π] 导致 cosθ 出现负半径。",
                    ),
                ),
                Triple(
                    "高等数学 · 考前 3 分钟自查表",
                    "第三页 · 速查总结与自测",
                    listOf(
                        "一、四步标准解题动作",
                        "Step 1：先在草稿纸画清积分区域 D，标出极点相对位置。",
                        "Step 2：把边界直角坐标方程代入 x = r·cosθ, y = r·sinθ 解出 r(θ)。",
                        "Step 3：先写雅可比行列式 r dr dθ，再写被积函数，防漏项。",
                        "Step 4：检查被积函数奇偶性与区域对称性，能约简先约简。",
                        "",
                        "二、常用华里士（Wallis）点火公式速记",
                        "• ∫_0^{π/2} cos³θ dθ = 2/3",
                        "• ∫_0^{π/2} cos⁴θ dθ = (3/4)·(1/2)·(π/2) = 3π/16",
                        "• ∫_0^{π/2} sin⁵θ dθ = (4/5)·(2/3) = 8/15",
                        "",
                        "—— 落笔 · 离线书房复习讲义 ——",
                    ),
                ),
            )

            val bgPaint = Paint().apply { color = Color.parseColor("#FFFDF9") }
            val headerBarPaint = Paint().apply { color = Color.parseColor("#E4ECE8") }
            val dividerPaint = Paint().apply {
                color = Color.parseColor("#E3DACB")
                strokeWidth = 1.5f
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2F5243")
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#786D61")
                textSize = 13f
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#28231D")
                textSize = 14f
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#A09588")
                textSize = 11f
            }

            pagesContent.forEachIndexed { idx, (title, subtitle, lines) ->
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, idx + 1).create()
                val page = document.startPage(pageInfo)
                val canvas: Canvas = page.canvas

                canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)
                canvas.drawRect(0f, 0f, pageWidth.toFloat(), 110f, headerBarPaint)
                canvas.drawText(title, 44f, 56f, titlePaint)
                canvas.drawText(subtitle, 44f, 84f, subPaint)
                canvas.drawLine(44f, 110f, pageWidth - 44f, 110f, dividerPaint)

                var y = 154f
                lines.forEach { line ->
                    if (line.isBlank()) {
                        y += 14f
                    } else {
                        canvas.drawText(line, 44f, y, bodyPaint)
                        y += 28f
                    }
                }

                canvas.drawLine(44f, pageHeight - 62f, pageWidth - 44f, pageHeight - 62f, dividerPaint)
                canvas.drawText("落笔资料库 · 本地离线 PDF 讲义", 44f, pageHeight - 38f, footerPaint)
                canvas.drawText("第 ${idx + 1} / ${pagesContent.size} 页", pageWidth - 110f, pageHeight - 38f, footerPaint)

                document.finishPage(page)
            }

            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            document.close()
        }

        return ImportedResourceFile(
            relativePath = "${LocalResourceManager.RESOURCE_DIR_NAME}/$fileName",
            originalFileName = "高数二重积分极坐标速查讲义.pdf",
            fileSizeBytes = outFile.length(),
            resolvedType = "pdf",
        )
    }

    fun generateDemoWordDocx(context: Context): ImportedResourceFile {
        val dir = LocalResourceManager.resourcesDir(context)
        val fileName = "demo_ds_tree_graph_outline.docx"
        val outFile = File(dir, fileName)

        val contentTypesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""

        val relsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val documentXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>专业课 · 数据结构：树与图高频考点提纲</w:t></w:r></w:p>
    <w:p><w:r><w:t>适用阶段：2026 冲刺强化阶段（可直接在落笔轻量预览，也可一键用 WPS / Word 打开编辑）</w:t></w:r></w:p>
    <w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>一、二叉树非递归遍历（核心手写模板）</w:t></w:r></w:p>
    <w:p><w:r><w:t>1. 中序非递归：一路向左压栈，栈顶出栈访问后转向右子树。</w:t></w:r></w:p>
    <w:p><w:r><w:t>2. 后序非递归易错点：必须维护 prev 指针记录最近一次已访问的节点。当 cur.right == null 或 cur.right == prev 时才允许弹出当前节点并更新 prev = cur，避免右子树反复入栈死循环。</w:t></w:r></w:p>
    <w:p><w:r><w:t>3. 线索二叉树：利用 n+1 个空链域，注意 ltag / rtag 为 1 表示线索、为 0 表示孩子指针。</w:t></w:r></w:p>
    <w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>二、图的最短路径与最小生成树对比</w:t></w:r></w:p>
    <w:p><w:r><w:t>• Dijkstra 算法：单源最短路径，要求边权非负，邻接矩阵 O(V²)，堆优化 O((V+E)logV)。</w:t></w:r></w:p>
    <w:p><w:r><w:t>• Floyd 算法：全源最短路径，允许负权边但不能有负权回路，三重循环 k 必须在最外层，时间复杂度 O(V³)。</w:t></w:r></w:p>
    <w:p><w:r><w:t>• Prim（加点法，适合稠密图）与 Kruskal（加边法 + 并查集，适合稀疏图）。</w:t></w:r></w:p>
    <w:p><w:pPr><w:pStyle w:val="Heading2"/></w:pPr><w:r><w:t>三、考前复盘清单</w:t></w:r></w:p>
    <w:p><w:r><w:t>完成 2019–2024 历年 408 树与图算法大题二刷，手写时间控制在每题 15 分钟以内。</w:t></w:r></w:p>
  </w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            fun addEntry(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            addEntry("[Content_Types].xml", contentTypesXml)
            addEntry("_rels/.rels", relsXml)
            addEntry("word/document.xml", documentXml)
        }

        return ImportedResourceFile(
            relativePath = "${LocalResourceManager.RESOURCE_DIR_NAME}/$fileName",
            originalFileName = "数据结构树与图高频考点提纲.docx",
            fileSizeBytes = outFile.length(),
            resolvedType = "word",
        )
    }
}
