package site.shoyabsiddique.wristplanner.report

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import site.shoyabsiddique.wristplanner.data.Metric
import site.shoyabsiddique.wristplanner.data.Store
import site.shoyabsiddique.wristplanner.reminders.millis
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** The report for the [length] days ending [end], from what is stored on the phone. */
fun storedReport(length: Long, end: LocalDate = LocalDate.now()): Report {
    val from = end.minusDays(length - 1)
    val since = from.atStartOfDay().millis()
    return report(
        from, end,
        Store.samples(Metric.HeartRate, since),
        Store.samples(Metric.SpO2, since),
        Store.samples(Metric.Steps, since),
        Store.samples(Metric.Hrv, since),
    )
}

/** One A4 page: a summary, then a line for each day. Fits up to 31 days. */
fun writePdf(report: Report, out: OutputStream) {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    val canvas = page.canvas
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f }
    val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
    val title = Paint(bold).apply { textSize = 18f }
    var y = 50f

    fun line(value: String, paint: Paint = text, gap: Float = 15f) {
        canvas.drawText(value, 40f, y, paint)
        y += gap
    }

    line("Health readings", title, 22f)
    line("${report.from.format(DATE)} to ${report.to.format(DATE)}", gap = 24f)

    report.heart?.let { line("Heart rate: average ${it.average} bpm, range ${it.low} to ${it.high}, ${it.count} readings") }
    report.oxygen?.let { line("SpO2: average ${it.average}%, range ${it.low} to ${it.high}, ${it.count} readings") }
    report.hrv?.let { line("Heart rate variability (RMSSD): average ${it.average} ms, range ${it.low} to ${it.high}, ${it.count} readings") }
    report.steps?.let { line("Steps: average $it a day") }
    y += 12f

    val columns = floatArrayOf(40f, 130f, 270f, 380f, 450f)
    fun row(cells: List<String>, paint: Paint) {
        cells.forEachIndexed { i, cell -> canvas.drawText(cell, columns[i], y, paint) }
        y += 15f
    }
    row(listOf("Day", "Heart rate: low / avg / high (n)", "SpO2: low / avg (n)", "Steps", "HRV ms"), bold)
    report.days.forEach { day ->
        row(
            listOf(
                day.date.format(SHORT),
                day.heart?.let { "${it.low} / ${it.average} / ${it.high}  (${it.count})" } ?: "-",
                day.oxygen?.let { "${it.low} / ${it.average}  (${it.count})" } ?: "-",
                day.steps?.let { "%,d".format(it) } ?: "-",
                day.hrv?.average?.toString() ?: "-",
            ),
            text,
        )
    }

    y = 790f
    line("From a consumer smartwatch (heart rate, SpO2, steps) and a phone camera (HRV). Not medical devices.")
    line("Automatic readings can include false values. Days without readings mean none were collected.")
    document.finishPage(page)
    document.writeTo(out)
    document.close()
}
