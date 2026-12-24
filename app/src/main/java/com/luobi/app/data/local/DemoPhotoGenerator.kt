package com.luobi.app.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 纯离线生成暖纸手绘风学习演示示意图（用于载入演示数据时直接验收带图待办、错题卡点与全屏缩放看图）。
 */
object DemoPhotoGenerator {
    private val paperBg = Color.parseColor("#FAF6EE")
    private val gridLine = Color.parseColor("#ECE4D6")
    private val inkDark = Color.parseColor("#2A241E")
    private val inkMuted = Color.parseColor("#6E6358")
    private val pine = Color.parseColor("#2F5243")
    private val pineSoft = Color.parseColor("#DDE8E2")
    private val vermilion = Color.parseColor("#B8523A")
    private val vermilionSoft = Color.parseColor("#F5E2DC")
    private val indigo = Color.parseColor("#3E5673")

    suspend fun generateMathPolarDiagram(context: Context): String = withContext(Dispatchers.IO) {
        val w = 1280
        val h = 920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        drawWarmPaperGrid(c, w, h)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 42f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = 28f
        }
        val pinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pine
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
        }
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            style = Paint.Style.STROKE
            strokeWidth = 4f
            strokeCap = Paint.Cap.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pineSoft
            style = Paint.Style.FILL
        }
        val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = vermilion
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
            strokeCap = Paint.Cap.ROUND
        }
        val redTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = vermilion
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        // 标题与右上角手账印章
        c.drawText("高数错题草图 · 二重积分极坐标换元", 64f, 92f, titlePaint)
        c.drawText("例题：积分区域 D : x² + y² ≤ 2x,  y ≥ 0", 64f, 140f, subPaint)

        val badgeRect = RectF(w - 220f, 52f, w - 64f, 112f)
        c.drawRoundRect(badgeRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vermilionSoft })
        c.drawRoundRect(badgeRect, 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = vermilion
            style = Paint.Style.STROKE
            strokeWidth = 3f
        })
        c.drawText("易错整理", w - 200f, 93f, redTextPaint)

        // 坐标系原点
        val ox = 250f
        val oy = 610f
        val rPx = 190f // 圆半径 = 1，圆心 (ox + rPx, oy)

        // 填充半圆积分区域 D (x^2 + y^2 <= 2x, y >= 0)
        val circleRect = RectF(ox, oy - rPx, ox + rPx * 2f, oy + rPx)
        c.drawArc(circleRect, 180f, 180f, true, fillPaint)
        c.drawArc(circleRect, 180f, 180f, false, pinePaint)

        // 下半圆虚线参考
        val dashedPaint = Paint(pinePaint).apply {
            color = inkMuted
            strokeWidth = 3f
            pathEffect = DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        c.drawArc(circleRect, 0f, 180f, false, dashedPaint)

        // 坐标轴
        c.drawLine(ox - 90f, oy, ox + rPx * 2f + 130f, oy, axisPaint)
        c.drawLine(ox, oy + 120f, ox, oy - rPx - 140f, axisPaint)
        // 箭头
        c.drawLine(ox + rPx * 2f + 130f, oy, ox + rPx * 2f + 110f, oy - 12f, axisPaint)
        c.drawLine(ox + rPx * 2f + 130f, oy, ox + rPx * 2f + 110f, oy + 12f, axisPaint)
        c.drawLine(ox, oy - rPx - 140f, ox - 12f, oy - rPx - 120f, axisPaint)
        c.drawLine(ox, oy - rPx - 140f, ox + 12f, oy - rPx - 120f, axisPaint)

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 30f
        }
        c.drawText("x", ox + rPx * 2f + 138f, oy + 10f, labelPaint)
        c.drawText("y", ox + 16f, oy - rPx - 122f, labelPaint)
        c.drawText("O", ox - 36f, oy + 36f, labelPaint)
        c.drawText("1", ox + rPx - 10f, oy + 36f, labelPaint)
        c.drawText("2", ox + rPx * 2f - 8f, oy + 36f, labelPaint)

        // 射线 r = 2 cos θ
        val angleRad = Math.toRadians(36.0)
        val rayLen = 2f * rPx * kotlin.math.cos(angleRad).toFloat()
        val px = ox + rayLen * kotlin.math.cos(angleRad).toFloat()
        val py = oy - rayLen * kotlin.math.sin(angleRad).toFloat()
        c.drawLine(ox, oy, px, py, redPaint)
        c.drawCircle(px, py, 9f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vermilion })
        c.drawText("r = 2cosθ", px + 14f, py - 10f, redTextPaint)
        c.drawText("θ", ox + 70f, oy - 22f, redTextPaint)
        c.drawArc(RectF(ox - 55f, oy - 55f, ox + 55f, oy + 55f), -36f, 36f, false, redPaint)

        // 右侧手写要点卡
        val noteCard = RectF(720f, 220f, w - 52f, 820f)
        c.drawRoundRect(noteCard, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFDF9") })
        c.drawRoundRect(noteCard, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3DACB")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        })

        val cardTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pine
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 25f
        }
        val smallRedPaint = Paint(redTextPaint).apply { textSize = 26f }
        c.drawText("换元三步核对", 756f, 286f, cardTitle)
        c.drawText("1. 令 x = r cosθ, y = r sinθ", 756f, 355f, bodyPaint)
        c.drawText("2. 确定角范围：θ ∈ [0, π/2]", 756f, 418f, bodyPaint)
        c.drawText("3. 确定径向：r ∈ [0, 2cosθ]", 756f, 481f, bodyPaint)

        // 朱砂重点框
        val warnRect = RectF(752f, 540f, w - 84f, 775f)
        c.drawRoundRect(warnRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vermilionSoft })
        c.drawText("易错提醒：", 780f, 598f, smallRedPaint)
        c.drawText("• 勿漏写雅可比行列式 r！", 780f, 654f, bodyPaint)
        c.drawText("  dxdy = r dr dθ", 780f, 704f, smallRedPaint)
        c.drawText("• 偏心圆上限不是常数 2", 780f, 752f, bodyPaint)

        val rel = LocalPhotoManager.saveBitmapToPrivateStorage(context, bmp)
        bmp.recycle()
        rel
    }

    suspend fun generateBinaryTreeDiagram(context: Context): String = withContext(Dispatchers.IO) {
        val w = 1280
        val h = 920
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        drawWarmPaperGrid(c, w, h)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 42f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            textSize = 28f
        }
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
        }
        val nodeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFDF9") }
        val nodeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = indigo
            style = Paint.Style.STROKE
            strokeWidth = 4.5f
        }
        val nodeText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 36f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val redText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = vermilion
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        c.drawText("数据结构笔记 · 二叉树非递归遍历栈帧", 64f, 92f, titlePaint)
        c.drawText("中序：一路向左入栈 → 弹出访问 → 转向右子树", 64f, 140f, subPaint)

        // 绘制二叉树节点坐标
        val nodes = mapOf(
            "A" to (360f to 280f),
            "B" to (210f to 440f),
            "C" to (510f to 440f),
            "D" to (140f to 620f),
            "E" to (280f to 620f),
            "F" to (590f to 620f),
        )
        val edges = listOf("A" to "B", "A" to "C", "B" to "D", "B" to "E", "C" to "F")
        edges.forEach { (p, ch) ->
            val (x1, y1) = nodes.getValue(p)
            val (x2, y2) = nodes.getValue(ch)
            c.drawLine(x1, y1, x2, y2, edgePaint)
        }
        nodes.forEach { (label, pos) ->
            val (x, y) = pos
            val isHighlight = label == "D" || label == "B"
            c.drawCircle(x, y, 42f, if (isHighlight) Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pineSoft } else nodeFill)
            c.drawCircle(x, y, 42f, if (isHighlight) Paint(nodeStroke).apply { color = pine } else nodeStroke)
            c.drawText(label, x, y + 13f, nodeText)
        }

        c.drawText("中序输出：D → B → E → A → C → F", 110f, 770f, redText)

        // 右侧栈帧演变卡片
        val card = RectF(690f, 220f, w - 52f, 820f)
        c.drawRoundRect(card, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFDF9") })
        c.drawRoundRect(card, 24f, 24f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3DACB")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        })

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pine
            textSize = 31f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
            textSize = 23.5f
        }
        val smallRed = Paint(redText).apply { textSize = 26f }
        c.drawText("栈顶演变速记", 726f, 286f, headerPaint)
        val stackSteps = listOf(
            "Step 1：压入 A→B→D（左链到底）",
            "Step 2：弹 D 访问，右空；弹 B 访问",
            "Step 3：转向 B.right=E 入栈并弹出",
            "Step 4：弹 A 访问，转向 C → F",
        )
        stackSteps.forEachIndexed { idx, line ->
            c.drawText(line, 726f, 358f + idx * 64f, bodyPaint)
        }

        // 后序双指针提示框
        val tipRect = RectF(722f, 616f, w - 84f, 780f)
        c.drawRoundRect(tipRect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = vermilionSoft })
        c.drawText("后序卡点：prev 指针防死循环", 750f, 674f, smallRed)
        c.drawText("条件：cur.right==null || cur.right==prev", 750f, 732f, bodyPaint)

        val rel = LocalPhotoManager.saveBitmapToPrivateStorage(context, bmp)
        bmp.recycle()
        rel
    }

    private fun drawWarmPaperGrid(canvas: Canvas, w: Int, h: Int) {
        canvas.drawColor(paperBg)
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = gridLine
            strokeWidth = 2f
        }
        val step = 48
        var x = step
        while (x < w) {
            canvas.drawLine(x.toFloat(), 0f, x.toFloat(), h.toFloat(), gridPaint)
            x += step
        }
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y.toFloat(), w.toFloat(), y.toFloat(), gridPaint)
            y += step
        }
        // 书房暖纸外框线
        val borderPath = Path().apply {
            addRoundRect(RectF(24f, 24f, w - 24f, h - 24f), 20f, 20f, Path.Direction.CW)
        }
        canvas.drawPath(
            borderPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DDD3C2")
                style = Paint.Style.STROKE
                strokeWidth = 3f
            },
        )
    }
}
