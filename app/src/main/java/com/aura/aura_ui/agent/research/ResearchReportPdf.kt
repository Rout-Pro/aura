package com.aura.aura_ui.agent.research

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.aura.aura_ui.collective.ClaimLabel
import com.aura.aura_ui.collective.ResearchProject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deep-research report -> real PDF export (Iris v19, Team I).
 *
 * The Research Lab UI (ecosystem/intelligence/collective) owns building the
 * project; this file only turns a finished report into an actual PDF with
 * Android's [PdfDocument] and hands it to the system share sheet. Sending
 * is always the user's tap — nothing is uploaded or sent from here.
 *
 * Honesty rules, enforced in the pure line-builder below (unit-tested):
 *  - A citation line is printed ONLY for a source that carries a real URL
 *    AND a retrieval time. Anything else is labelled "not retrieved — no
 *    citation", never dressed up as a reference.
 *  - A claim labelled VERIFIED with no retrieved source behind it is
 *    downgraded to UNVERIFIED in the PDF, with the reason printed. The
 *    export never upgrades a label and never invents a source.
 *  - Every claim prints its label (verified / unverified / hypothesis /
 *    AI suggestion / missing evidence) next to the claim itself.
 *
 * Wiring for the UI team: build the model with [ResearchReportPdf.fromProject]
 * (or construct [ResearchReportExport] directly), call
 * [ResearchReportPdf.exportToCache] off the main thread, then
 * [ResearchReportPdf.share] from the button tap. The file lands in
 * `cacheDir/research-reports/`, already covered by the existing
 * `cache-path` entry in `res/xml/file_paths.xml` — no manifest change.
 */

/** One source as it may appear in the PDF. Nulls stay null — never filled in. */
data class ExportSource(
    val title: String,
    val url: String?,
    val kindLabel: String,
    val publishedAtMs: Long? = null,
    /** Set only when the source was actually fetched/read. */
    val retrievedAtMs: Long? = null,
) {
    /** A source may be cited only when it is real and was really read. */
    val isCitable: Boolean get() = !url.isNullOrBlank() && retrievedAtMs != null
}

/** One claim with its honest label and the sources actually behind it. */
data class ExportClaim(
    val text: String,
    val label: ClaimLabel,
    val sources: List<ExportSource> = emptyList(),
) {
    /**
     * The label the PDF may print. VERIFIED requires at least one citable
     * source; without one the claim is unverified, whatever the caller said.
     */
    val effectiveLabel: ClaimLabel
        get() = if (label == ClaimLabel.VERIFIED && sources.none { it.isCitable }) {
            ClaimLabel.UNVERIFIED
        } else {
            label
        }

    val wasDowngraded: Boolean get() = effectiveLabel != label
}

/** The whole report to export. [summary] may be blank — then none is printed. */
data class ResearchReportExport(
    val title: String,
    val summary: String,
    val claims: List<ExportClaim>,
    val generatedAtMs: Long,
)

/** One laid-out line of the PDF, before Android drawing. Pure and testable. */
data class PdfLine(val text: String, val style: Style) {
    enum class Style { TITLE, HEADING, BODY, SMALL, LABEL_VERIFIED, LABEL_CAUTION }
}

object ResearchReportPdf {

    /**
     * Adapter from the Research Lab model. Claim -> evidence -> source links
     * are followed exactly as recorded; a claim with no linked evidence gets
     * no sources (and therefore cannot print as verified). Hypotheses are
     * exported as HYPOTHESIS claims with no sources.
     */
    fun fromProject(
        project: ResearchProject,
        title: String = project.question,
        summary: String = project.planSummary.orEmpty(),
        generatedAtMs: Long = System.currentTimeMillis(),
    ): ResearchReportExport {
        val evidenceById = project.evidence.associateBy { it.id }
        val sourceById = project.sources.associateBy { it.id }
        val claims = project.claims.map { claim ->
            val sources = claim.evidenceIds
                .mapNotNull { evidenceById[it] }
                .mapNotNull { sourceById[it.sourceId] }
                .distinctBy { it.id }
                .map { source ->
                    ExportSource(
                        title = source.title,
                        url = source.url,
                        kindLabel = source.kind.name.lowercase(Locale.US).replace('_', ' '),
                        publishedAtMs = source.publishedAtMs,
                        retrievedAtMs = source.retrievedAtMs,
                    )
                }
            ExportClaim(text = claim.text, label = claim.label, sources = sources)
        }
        val hypotheses = project.hypotheses.map {
            ExportClaim(text = it.statement, label = ClaimLabel.HYPOTHESIS)
        }
        return ResearchReportExport(
            title = title,
            summary = summary,
            claims = claims + hypotheses,
            generatedAtMs = generatedAtMs,
        )
    }

    /** Human label printed beside every claim. Hype is never called verified. */
    fun labelText(label: ClaimLabel): String = when (label) {
        ClaimLabel.VERIFIED -> "VERIFIED"
        ClaimLabel.UNVERIFIED -> "UNVERIFIED — not confirmed"
        ClaimLabel.HYPOTHESIS -> "HYPOTHESIS — andaaza, pakka nahi"
        ClaimLabel.AI_SUGGESTION -> "AI SUGGESTION — sujhaav, saboot nahi"
        ClaimLabel.MISSING_EVIDENCE -> "MISSING EVIDENCE — saboot nahi mila"
    }

    /**
     * The full document as styled lines: title, date, summary, each claim
     * with its label and its real sources, then a sources section listing
     * only citable sources. Pure JVM so the honesty rules are unit-tested
     * without Android.
     */
    fun buildLines(report: ResearchReportExport): List<PdfLine> {
        val lines = mutableListOf<PdfLine>()
        val title = report.title.trim().ifBlank { "Research report" }
        lines += PdfLine(title, PdfLine.Style.TITLE)
        lines += PdfLine(
            "Iris deep research report · ${formatDate(report.generatedAtMs)}",
            PdfLine.Style.SMALL,
        )
        lines += PdfLine(
            "Har daave ke saath uska label hai. Citation sirf usi source ki hai " +
                "jo asal mein padha gaya tha — nakli source kabhi nahi.",
            PdfLine.Style.SMALL,
        )

        val summary = report.summary.trim()
        if (summary.isNotEmpty()) {
            lines += PdfLine("Saar (summary)", PdfLine.Style.HEADING)
            lines += PdfLine(summary, PdfLine.Style.BODY)
        }

        lines += PdfLine("Daave (claims)", PdfLine.Style.HEADING)
        if (report.claims.isEmpty()) {
            lines += PdfLine(
                "Is report mein koi daava darj nahi hai.",
                PdfLine.Style.BODY,
            )
        }
        report.claims.forEachIndexed { index, claim ->
            val style = if (claim.effectiveLabel == ClaimLabel.VERIFIED) {
                PdfLine.Style.LABEL_VERIFIED
            } else {
                PdfLine.Style.LABEL_CAUTION
            }
            lines += PdfLine(
                "${index + 1}. [${labelText(claim.effectiveLabel)}]",
                style,
            )
            lines += PdfLine(claim.text.trim(), PdfLine.Style.BODY)
            if (claim.wasDowngraded) {
                lines += PdfLine(
                    "Note: ye daava VERIFIED kaha gaya tha, lekin iske peeche koi " +
                        "padha hua source nahi hai — isliye UNVERIFIED chhapa hai.",
                    PdfLine.Style.SMALL,
                )
            }
            val citable = claim.sources.filter { it.isCitable }
            val notCitable = claim.sources.filterNot { it.isCitable }
            if (citable.isEmpty() && notCitable.isEmpty()) {
                lines += PdfLine(
                    "Sources: koi source darj nahi — ye daava source se pakka nahi hai.",
                    PdfLine.Style.SMALL,
                )
            }
            citable.forEach { source ->
                lines += PdfLine("Source: ${citationLine(source)}", PdfLine.Style.SMALL)
            }
            notCitable.forEach { source ->
                lines += PdfLine(
                    "Source (padha nahi gaya, citation nahi): ${source.title.trim()}",
                    PdfLine.Style.SMALL,
                )
            }
        }

        val allCitable = report.claims.flatMap { it.sources }
            .filter { it.isCitable }
            .distinctBy { it.url }
        lines += PdfLine("Sources", PdfLine.Style.HEADING)
        if (allCitable.isEmpty()) {
            lines += PdfLine(
                "Koi padha hua source nahi hai — isliye koi citation nahi chhapi. " +
                    "Kuch bhi banakar nahi likha gaya.",
                PdfLine.Style.BODY,
            )
        } else {
            allCitable.forEachIndexed { index, source ->
                lines += PdfLine("[${index + 1}] ${citationLine(source)}", PdfLine.Style.SMALL)
            }
        }
        return lines
    }

    /** Citation text for a citable source; callers must check [ExportSource.isCitable]. */
    fun citationLine(source: ExportSource): String {
        val parts = mutableListOf(source.title.trim())
        parts += source.kindLabel
        source.publishedAtMs?.let { parts += "published ${formatDate(it)}" }
        source.retrievedAtMs?.let { parts += "retrieved ${formatDate(it)}" }
        source.url?.takeIf { it.isNotBlank() }?.let { parts += it.trim() }
        return parts.filter { it.isNotBlank() }.joinToString(" — ")
    }

    fun formatDate(epochMs: Long): String =
        SimpleDateFormat("d MMMM yyyy, h:mm a", Locale.US).format(Date(epochMs))

    /** Safe file name from the title; never empty, never path-like. */
    fun fileNameFor(report: ResearchReportExport): String {
        val slug = report.title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(48)
            .trim('-')
            .ifBlank { "research-report" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US)
            .format(Date(report.generatedAtMs))
        return "iris-$slug-$stamp.pdf"
    }

    /**
     * Render the PDF into `cacheDir/research-reports/` and return the file.
     * Blocking disk + drawing work — call off the main thread.
     */
    fun exportToCache(context: Context, report: ResearchReportExport): File {
        val dir = File(context.cacheDir, "research-reports").apply { mkdirs() }
        val outFile = File(dir, fileNameFor(report))
        val pdf = PdfDocument()
        try {
            renderInto(pdf, buildLines(report), report.generatedAtMs)
            FileOutputStream(outFile).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        return outFile
    }

    /** Share-sheet intent for an exported PDF. The user picks where it goes. */
    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Open the system share sheet. Call from a user tap, on the main thread. */
    fun share(context: Context, file: File) {
        context.startActivity(
            Intent.createChooser(shareIntent(context, file), "Research report bhejo"),
        )
    }

    // ── Android drawing ──────────────────────────────────────────────────
    // A4 at 72dpi. Text is word-wrapped by measured width (not character
    // count) so long URLs and Hindi text break cleanly; pages flow as
    // needed and every page carries a footer with date + page number.

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 48f
    private val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2

    private fun paintFor(style: PdfLine.Style): Paint = Paint().apply {
        isAntiAlias = true
        when (style) {
            PdfLine.Style.TITLE -> {
                color = Color.BLACK; textSize = 20f; isFakeBoldText = true
            }
            PdfLine.Style.HEADING -> {
                color = Color.BLACK; textSize = 14f; isFakeBoldText = true
            }
            PdfLine.Style.BODY -> {
                color = Color.rgb(30, 30, 30); textSize = 11.5f
            }
            PdfLine.Style.SMALL -> {
                color = Color.DKGRAY; textSize = 9.5f
            }
            PdfLine.Style.LABEL_VERIFIED -> {
                color = Color.rgb(18, 110, 52); textSize = 11f; isFakeBoldText = true
            }
            PdfLine.Style.LABEL_CAUTION -> {
                color = Color.rgb(160, 84, 0); textSize = 11f; isFakeBoldText = true
            }
        }
        if (style == PdfLine.Style.SMALL) typeface = Typeface.MONOSPACE
    }

    private fun lineHeight(style: PdfLine.Style): Float = when (style) {
        PdfLine.Style.TITLE -> 26f
        PdfLine.Style.HEADING -> 22f
        PdfLine.Style.BODY -> 16f
        PdfLine.Style.SMALL -> 13f
        PdfLine.Style.LABEL_VERIFIED, PdfLine.Style.LABEL_CAUTION -> 18f
    }

    private fun spaceBefore(style: PdfLine.Style): Float = when (style) {
        PdfLine.Style.HEADING -> 14f
        PdfLine.Style.LABEL_VERIFIED, PdfLine.Style.LABEL_CAUTION -> 10f
        else -> 3f
    }

    /** Word-wrap by measured width; over-long words (URLs) are hard-split. */
    internal fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            var current = ""
            for (word in paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                when {
                    paint.measureText(candidate) <= maxWidth -> current = candidate
                    paint.measureText(word) <= maxWidth -> {
                        if (current.isNotEmpty()) out += current
                        current = word
                    }
                    else -> {
                        if (current.isNotEmpty()) out += current
                        var rest = word
                        while (paint.measureText(rest) > maxWidth && rest.length > 1) {
                            var cut = rest.length
                            while (cut > 1 && paint.measureText(rest.substring(0, cut)) > maxWidth) {
                                cut--
                            }
                            out += rest.substring(0, cut)
                            rest = rest.substring(cut)
                        }
                        current = rest
                    }
                }
            }
            out += current
        }
        return out.ifEmpty { listOf("") }
    }

    private fun renderInto(pdf: PdfDocument, lines: List<PdfLine>, generatedAtMs: Long) {
        val footerPaint = Paint().apply {
            color = Color.GRAY; textSize = 8.5f; isAntiAlias = true
        }
        var pageNumber = 1
        fun startPage(): PdfDocument.Page =
            pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create())

        var page = startPage()
        var canvas = page.canvas
        var y = MARGIN + 16f

        fun finishPage() {
            val footer = "Iris research report · ${formatDate(generatedAtMs)} · page $pageNumber"
            canvas.drawText(footer, MARGIN, PAGE_HEIGHT - 28f, footerPaint)
            pdf.finishPage(page)
            pageNumber++
        }

        for (line in lines) {
            val paint = paintFor(line.style)
            val height = lineHeight(line.style)
            y += spaceBefore(line.style)
            for (wrapped in wrap(line.text, paint, CONTENT_WIDTH)) {
                if (y > PAGE_HEIGHT - MARGIN - 12f) {
                    finishPage()
                    page = startPage()
                    canvas = page.canvas
                    y = MARGIN + 16f
                }
                if (wrapped.isNotEmpty()) canvas.drawText(wrapped, MARGIN, y, paint)
                y += height
            }
        }
        finishPage()
    }
}
