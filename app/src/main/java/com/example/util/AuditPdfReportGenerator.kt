package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.model.CountSessionStatus
import com.example.data.model.CountVarianceStatus
import com.example.data.model.InventoryItem
import com.example.data.model.Workspace
import com.example.util.QuantityAndSortUtils.formatDisplayQty
import com.example.util.QuantityAndSortUtils.formatSignedDisplayQty
import com.example.util.QuantityAndSortUtils.naturalSkuComparator
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class AuditPdfRowModel(
    val sku: String,
    val itemName: String,
    val uom: String,
    val erpBalance: String,
    val physicalCount: String,
    val goodQty: String,
    val damagedQty: String,
    val variance: String,
    val reason: String,
    val countedBy: String,
    val varianceStatus: CountVarianceStatus,
    val recountRequired: Boolean,
)

data class AuditPdfReportModel(
    val workspaceName: String,
    val sessionTitle: String,
    val sessionStatus: String,
    val generatedAtLabel: String,
    val toleranceLabel: String,
    val overallAccuracyPercent: Int?,
    val countedSkus: Int,
    val totalSkus: Int,
    val matchedSkus: Int,
    val shortageSkus: Int,
    val overageSkus: Int,
    val recountPendingSkus: Int,
    val rows: List<AuditPdfRowModel>,
)

object AuditPdfReportGenerator {

    private const val PAGE_WIDTH = 842 // A4 Landscape in PostScript points
    private const val PAGE_HEIGHT = 595
    private const val MARGIN_H = 28f
    private const val MARGIN_TOP = 26f
    private const val MARGIN_BOTTOM = 28f
    private const val SIGNATURE_BLOCK_HEIGHT = 88f

    fun suggestedFilename(now: Date = Date()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(now)
        return "Markhor_Audit_SignOff_$stamp.pdf"
    }

    fun buildReportModel(
        workspace: Workspace?,
        items: List<InventoryItem>,
        now: Date = Date(),
    ): AuditPdfReportModel {
        val accuracy = DashboardAnalyticsUtils.computeInventoryAccuracy(items)
        val countedItems = items
            .filter { it.isCounted }
            .sortedWith(
                naturalSkuComparator(
                    skuSelector = { it.sku },
                    nameSelector = { it.name },
                )
            )
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(now)
        val tolerance = workspace?.resolvedVarianceTolerancePct ?: Workspace.DEFAULT_VARIANCE_TOLERANCE_PCT
        val toleranceStr = if (tolerance % 1.0 == 0.0) {
            "${tolerance.toInt()}%"
        } else {
            String.format(Locale.US, "%.1f%%", tolerance)
        }
        val rows = countedItems.map { item ->
            val reasonText = buildString {
                if (item.varianceReason.isNotBlank()) {
                    append(item.varianceReason)
                } else if (item.varianceStatus == CountVarianceStatus.MATCH) {
                    append("Matched")
                } else {
                    append("—")
                }
                if (item.recountRequired) {
                    append(" [RECOUNT]")
                } else if (item.recountVerifiedByName.isNotBlank()) {
                    append(" [Verified]")
                }
            }
            AuditPdfRowModel(
                sku = item.sku.ifBlank { "—" },
                itemName = item.name.ifBlank { "Unnamed SKU" },
                uom = item.uom.ifBlank { "pcs" },
                erpBalance = formatDisplayQty(item.inStockQty),
                physicalCount = item.physicalCountQty?.let { formatDisplayQty(it) } ?: "—",
                goodQty = item.effectiveGoodCountQty?.let { formatDisplayQty(it) } ?: "—",
                damagedQty = item.effectiveDamagedCountQty?.let { formatDisplayQty(it) } ?: "—",
                variance = item.countVariance?.let { formatSignedDisplayQty(it) } ?: "—",
                reason = reasonText,
                countedBy = item.countedByName.ifBlank { "—" },
                varianceStatus = item.varianceStatus,
                recountRequired = item.recountRequired,
            )
        }

        val sessionStatus = if (workspace?.isSessionLocked == true) {
            CountSessionStatus.LOCKED.label
        } else {
            workspace?.activeSessionStatus ?: CountSessionStatus.ACTIVE.label
        }

        return AuditPdfReportModel(
            workspaceName = workspace?.name?.ifBlank { "Markhor ERP Workspace" } ?: "Markhor ERP Workspace",
            sessionTitle = workspace?.resolvedSessionTitle ?: "Continuous Stocktake",
            sessionStatus = sessionStatus,
            generatedAtLabel = stamp,
            toleranceLabel = toleranceStr,
            overallAccuracyPercent = if (countedItems.isEmpty()) null else accuracy.overallAccuracyPercent.roundToInt(),
            countedSkus = countedItems.size,
            totalSkus = items.size,
            matchedSkus = countedItems.count { it.varianceStatus == CountVarianceStatus.MATCH },
            shortageSkus = countedItems.count { it.varianceStatus == CountVarianceStatus.SHORTAGE },
            overageSkus = countedItems.count { it.varianceStatus == CountVarianceStatus.OVERAGE },
            recountPendingSkus = countedItems.count { it.recountRequired },
            rows = rows,
        )
    }

    fun generatePdfFile(
        context: Context,
        workspace: Workspace?,
        items: List<InventoryItem>,
        now: Date = Date(),
    ): Result<File> = runCatching {
        val model = buildReportModel(workspace, items, now)
        val reportsDir = File(context.cacheDir, "reports").apply {
            if (!exists()) mkdirs()
        }
        pruneStaleReportPdfs(reportsDir, keepLatest = 2)
        val outFile = File(reportsDir, suggestedFilename(now))
        val doc = PdfDocument()
        try {
            renderPdfDocument(doc, model)
            FileOutputStream(outFile).use { stream ->
                doc.writeTo(stream)
            }
        } finally {
            doc.close()
        }
        outFile
    }

    internal fun pruneStaleReportPdfs(reportsDir: File, keepLatest: Int = 2) {
        val existingPdfs = reportsDir.listFiles { file ->
            file.isFile && file.extension.equals("pdf", ignoreCase = true)
        }?.sortedByDescending { it.lastModified() }.orEmpty()
        if (existingPdfs.size > keepLatest) {
            existingPdfs.drop(keepLatest).forEach { stale ->
                runCatching { stale.delete() }
            }
        }
    }

    fun buildShareIntent(context: Context, pdfFile: File, sessionTitle: String): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Markhor ERP Audit Report — $sessionTitle")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun renderPdfDocument(doc: PdfDocument, model: AuditPdfReportModel) {
        val contentWidth = PAGE_WIDTH - (MARGIN_H * 2f)
        val bottomLimit = PAGE_HEIGHT - MARGIN_BOTTOM - 16f

        val colWidths = floatArrayOf(
            68f,  // SKU
            148f, // Item Name
            64f,  // ERP Bal.
            72f,  // Physical Count
            60f,  // Good
            60f,  // Damaged
            66f,  // Variance
            148f, // Reason
            contentWidth - (68f + 148f + 64f + 72f + 60f + 60f + 66f + 148f), // Counted By (~100f)
        )

        val headers = listOf(
            "SKU", "Item Name", "ERP Bal.", "Physical", "Good", "Damaged", "Variance", "Reason", "Counted By"
        )
        val rightAlignedCols = setOf(2, 3, 4, 5, 6)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(29, 78, 216)
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 8.5f
        }
        val rightMetaPaint = Paint(metaPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(22, 101, 52)
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val headerLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val headerRightPaint = Paint(headerLeftPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cellLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = 8f
            textAlign = Paint.Align.LEFT
        }
        val cellRightPaint = Paint(cellLeftPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val boldTypeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        val varianceMatchPaint = Paint(cellRightPaint).apply {
            typeface = boldTypeface
            color = Color.rgb(22, 101, 52)
        }
        val varianceShortPaint = Paint(cellRightPaint).apply {
            typeface = boldTypeface
            color = Color.rgb(180, 83, 9)
        }
        val varianceOverPaint = Paint(cellRightPaint).apply {
            typeface = boldTypeface
            color = Color.rgb(185, 28, 28)
        }
        val varianceUncountedPaint = Paint(cellRightPaint).apply {
            typeface = boldTypeface
            color = Color.rgb(71, 85, 105)
        }
        val recountReasonPaint = Paint(cellLeftPaint).apply {
            typeface = boldTypeface
            color = Color.rgb(109, 40, 217)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(203, 213, 225)
            strokeWidth = 0.7f
            style = Paint.Style.STROKE
        }
        val zebraPaint = Paint().apply {
            color = Color.rgb(248, 250, 252)
            style = Paint.Style.FILL
        }
        val headerFillPaint = Paint().apply {
            color = Color.rgb(30, 64, 175)
            style = Paint.Style.FILL
        }
        val kpiBgPaint = Paint().apply {
            color = Color.rgb(240, 253, 244)
            style = Paint.Style.FILL
        }
        val kpiBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(134, 239, 172)
            strokeWidth = 1f
            style = Paint.Style.STROKE
        }

        // Stream PDF pages sequentially and render "Page X" in each footer
        val rowHeight = 20f
        val tableHeaderHeight = 22f

        var pageNum = 1
        var pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas

        var y = drawFullHeader(
            canvas = canvas,
            model = model,
            contentWidth = contentWidth,
            brandPaint = brandPaint,
            titlePaint = titlePaint,
            metaPaint = metaPaint,
            rightMetaPaint = rightMetaPaint,
            kpiValuePaint = kpiValuePaint,
            kpiBgPaint = kpiBgPaint,
            kpiBorderPaint = kpiBorderPaint,
        )

        y = drawTableHeader(
            canvas = canvas,
            topY = y,
            rowHeight = tableHeaderHeight,
            colWidths = colWidths,
            headers = headers,
            rightAlignedCols = rightAlignedCols,
            headerFillPaint = headerFillPaint,
            headerLeftPaint = headerLeftPaint,
            headerRightPaint = headerRightPaint,
        )

        if (model.rows.isEmpty()) {
            val emptyBox = RectF(MARGIN_H, y, MARGIN_H + contentWidth, y + 32f)
            canvas.drawRect(emptyBox, zebraPaint)
            canvas.drawRect(emptyBox, borderPaint)
            canvas.drawText(
                "No counted SKUs recorded in this session yet.",
                MARGIN_H + 10f,
                y + 19f,
                metaPaint,
            )
            y += 40f
        } else {
            model.rows.forEachIndexed { idx, row ->
                if (y + rowHeight > bottomLimit) {
                    drawPageFooter(canvas, pageNum, model.generatedAtLabel, metaPaint, rightMetaPaint)
                    doc.finishPage(page)
                    pageNum++
                    pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                    page = doc.startPage(pageInfo)
                    canvas = page.canvas
                    y = MARGIN_TOP
                    canvas.drawText(
                        "${model.workspaceName} · ${model.sessionTitle} (Continued)",
                        MARGIN_H,
                        y + 10f,
                        titlePaint,
                    )
                    y += 18f
                    y = drawTableHeader(
                        canvas = canvas,
                        topY = y,
                        rowHeight = tableHeaderHeight,
                        colWidths = colWidths,
                        headers = headers,
                        rightAlignedCols = rightAlignedCols,
                        headerFillPaint = headerFillPaint,
                        headerLeftPaint = headerLeftPaint,
                        headerRightPaint = headerRightPaint,
                    )
                }

                drawTableRow(
                    canvas = canvas,
                    topY = y,
                    rowHeight = rowHeight,
                    row = row,
                    rowIndex = idx,
                    colWidths = colWidths,
                    rightAlignedCols = rightAlignedCols,
                    zebraPaint = zebraPaint,
                    borderPaint = borderPaint,
                    cellLeftPaint = cellLeftPaint,
                    cellRightPaint = cellRightPaint,
                    varianceMatchPaint = varianceMatchPaint,
                    varianceShortPaint = varianceShortPaint,
                    varianceOverPaint = varianceOverPaint,
                    varianceUncountedPaint = varianceUncountedPaint,
                    recountReasonPaint = recountReasonPaint,
                )
                y += rowHeight
            }
        }

        // Signature Boxes at bottom
        if (y + SIGNATURE_BLOCK_HEIGHT + 10f > bottomLimit) {
            drawPageFooter(canvas, pageNum, model.generatedAtLabel, metaPaint, rightMetaPaint)
            doc.finishPage(page)
            pageNum++
            pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
            page = doc.startPage(pageInfo)
            canvas = page.canvas
            y = MARGIN_TOP + 12f
        } else {
            y += 16f
        }

        drawSignatureBoxes(
            canvas = canvas,
            topY = y,
            contentWidth = contentWidth,
            titlePaint = titlePaint,
            metaPaint = metaPaint,
            borderPaint = borderPaint,
            headerBg = zebraPaint,
        )
        drawPageFooter(canvas, pageNum, model.generatedAtLabel, metaPaint, rightMetaPaint)
        doc.finishPage(page)
    }

    private fun drawFullHeader(
        canvas: Canvas,
        model: AuditPdfReportModel,
        contentWidth: Float,
        brandPaint: Paint,
        titlePaint: Paint,
        metaPaint: Paint,
        rightMetaPaint: Paint,
        kpiValuePaint: Paint,
        kpiBgPaint: Paint,
        kpiBorderPaint: Paint,
    ): Float {
        var y = MARGIN_TOP
        canvas.drawText("MARKHOR ERP — STOCKTAKE AUDIT SIGN-OFF REPORT", MARGIN_H, y + 12f, brandPaint)

        // Accuracy KPI card on top right
        val kpiWidth = 176f
        val kpiLeft = MARGIN_H + contentWidth - kpiWidth
        val kpiRect = RectF(kpiLeft, y, MARGIN_H + contentWidth, y + 58f)
        canvas.drawRoundRect(kpiRect, 6f, 6f, kpiBgPaint)
        canvas.drawRoundRect(kpiRect, 6f, 6f, kpiBorderPaint)

        val accLabel = model.overallAccuracyPercent?.let { "$it%" } ?: "N/A"
        canvas.drawText(accLabel, kpiRect.right - 10f, y + 23f, kpiValuePaint)
        canvas.drawText("Inventory Accuracy", kpiRect.right - 10f, y + 36f, rightMetaPaint)
        canvas.drawText(
            "${model.countedSkus}/${model.totalSkus} Counted · ${model.recountPendingSkus} Recount",
            kpiRect.right - 10f,
            y + 49f,
            rightMetaPaint,
        )

        y += 22f
        canvas.drawText("Workspace: ${model.workspaceName}", MARGIN_H, y + 8f, titlePaint)
        y += 14f
        canvas.drawText(
            "Session: ${model.sessionTitle} [${model.sessionStatus}]   |   Tolerance: ±${model.toleranceLabel}   |   Generated: ${model.generatedAtLabel}",
            MARGIN_H,
            y + 8f,
            metaPaint,
        )
        y += 14f
        canvas.drawText(
            "Match: ${model.matchedSkus}   ·   Short (-): ${model.shortageSkus}   ·   Extra (+): ${model.overageSkus}   ·   Pending Recounts: ${model.recountPendingSkus}",
            MARGIN_H,
            y + 8f,
            metaPaint,
        )
        return y + 18f
    }

    private fun drawTableHeader(
        canvas: Canvas,
        topY: Float,
        rowHeight: Float,
        colWidths: FloatArray,
        headers: List<String>,
        rightAlignedCols: Set<Int>,
        headerFillPaint: Paint,
        headerLeftPaint: Paint,
        headerRightPaint: Paint,
    ): Float {
        val totalWidth = colWidths.sum()
        canvas.drawRect(MARGIN_H, topY, MARGIN_H + totalWidth, topY + rowHeight, headerFillPaint)
        var x = MARGIN_H
        headers.forEachIndexed { col, title ->
            val colW = colWidths[col]
            val p = if (col in rightAlignedCols) headerRightPaint else headerLeftPaint
            val textX = if (col in rightAlignedCols) x + colW - 5f else x + 5f
            canvas.drawText(title, textX, topY + 14f, p)
            x += colW
        }
        return topY + rowHeight
    }

    private fun drawTableRow(
        canvas: Canvas,
        topY: Float,
        rowHeight: Float,
        row: AuditPdfRowModel,
        rowIndex: Int,
        colWidths: FloatArray,
        rightAlignedCols: Set<Int>,
        zebraPaint: Paint,
        borderPaint: Paint,
        cellLeftPaint: Paint,
        cellRightPaint: Paint,
        varianceMatchPaint: Paint,
        varianceShortPaint: Paint,
        varianceOverPaint: Paint,
        varianceUncountedPaint: Paint,
        recountReasonPaint: Paint,
    ) {
        val totalWidth = colWidths.sum()
        if (rowIndex % 2 == 1) {
            canvas.drawRect(MARGIN_H, topY, MARGIN_H + totalWidth, topY + rowHeight, zebraPaint)
        }
        canvas.drawRect(MARGIN_H, topY, MARGIN_H + totalWidth, topY + rowHeight, borderPaint)

        val values = listOf(
            row.sku,
            row.itemName,
            row.erpBalance,
            row.physicalCount,
            row.goodQty,
            row.damagedQty,
            row.variance,
            row.reason,
            row.countedBy,
        )

        var x = MARGIN_H
        values.forEachIndexed { col, raw ->
            val colW = colWidths[col]
            if (col > 0) {
                canvas.drawLine(x, topY, x, topY + rowHeight, borderPaint)
            }
            val paint = when {
                col == 6 -> when (row.varianceStatus) {
                    CountVarianceStatus.MATCH -> varianceMatchPaint
                    CountVarianceStatus.SHORTAGE -> varianceShortPaint
                    CountVarianceStatus.OVERAGE -> varianceOverPaint
                    CountVarianceStatus.UNCOUNTED -> varianceUncountedPaint
                }
                col == 7 && row.recountRequired -> recountReasonPaint
                col in rightAlignedCols -> cellRightPaint
                else -> cellLeftPaint
            }
            val clipped = fitTextToWidth(raw, paint, (colW - 10f).coerceAtLeast(18f))
            val textX = if (col in rightAlignedCols) x + colW - 5f else x + 5f
            canvas.drawText(clipped, textX, topY + 13f, paint)
            x += colW
        }
    }

    private fun drawSignatureBoxes(
        canvas: Canvas,
        topY: Float,
        contentWidth: Float,
        titlePaint: Paint,
        metaPaint: Paint,
        borderPaint: Paint,
        headerBg: Paint,
    ) {
        val gap = 14f
        val boxWidth = (contentWidth - gap * 2f) / 3f
        val titles = listOf(
            "Counted By",
            "Warehouse Supervisor",
            "Operations Manager",
        )
        titles.forEachIndexed { index, roleTitle ->
            val left = MARGIN_H + index * (boxWidth + gap)
            val right = left + boxWidth
            val bottom = topY + SIGNATURE_BLOCK_HEIGHT

            val boxRect = RectF(left, topY, right, bottom)
            val titleBand = RectF(left, topY, right, topY + 20f)
            canvas.drawRect(titleBand, headerBg)
            canvas.drawRect(boxRect, borderPaint)
            canvas.drawLine(left, topY + 20f, right, topY + 20f, borderPaint)

            canvas.drawText(roleTitle, left + 8f, topY + 13.5f, titlePaint)
            canvas.drawText("Name:", left + 8f, topY + 38f, metaPaint)
            canvas.drawLine(left + 44f, topY + 39f, right - 10f, topY + 39f, borderPaint)
            canvas.drawText("Sign:", left + 8f, topY + 60f, metaPaint)
            canvas.drawLine(left + 44f, topY + 61f, right - 10f, topY + 61f, borderPaint)
            canvas.drawText("Date:", left + 8f, topY + 79f, metaPaint)
            canvas.drawLine(left + 44f, topY + 80f, right - 10f, topY + 80f, borderPaint)
        }
    }

    private fun drawPageFooter(
        canvas: Canvas,
        pageNumber: Int,
        generatedAt: String,
        metaPaint: Paint,
        rightMetaPaint: Paint,
    ) {
        val y = PAGE_HEIGHT - 12f
        canvas.drawText("Markhor ERP Audit Sign-Off · $generatedAt", MARGIN_H, y, metaPaint)
        canvas.drawText("Page $pageNumber", PAGE_WIDTH - MARGIN_H, y, rightMetaPaint)
    }

    private fun fitTextToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = paint.breakText(text, true, maxWidth - paint.measureText("…"), null)
        if (end <= 0) return ""
        if (end >= text.length) return text
        return text.substring(0, end.coerceAtLeast(1)).trimEnd() + "…"
    }
}
