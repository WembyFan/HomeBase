package com.homebase.app.email

import com.homebase.app.data.SuggestKind
import java.time.DateTimeException
import java.time.LocalDate

/** Finds money amounts and dates in email text. */
object Parse {
    private val I = setOf(RegexOption.IGNORE_CASE)

    private const val NUM = """\d{1,3}(?:[,.\s]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""
    private val AMOUNT = Regex("""(?:€|eur\b|£|gbp\b|\$|usd\b)\s?($NUM)|($NUM)\s?(?:€|eur\b)""", I)
    private val AMOUNT_CONTEXT = Regex("""total|amount|due|charged?|price|renew|pay|balance|bill|cost|premium|debit""", I)

    /** The amount most likely to be what you pay (near "total", "amount due", etc.), or the first one. */
    fun amount(text: String): Double? {
        val found = AMOUNT.findAll(text).mapNotNull { m ->
            val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
            val value = number(raw) ?: return@mapNotNull null
            if (value <= 0.0 || value > 100_000) return@mapNotNull null
            val before = text.substring(maxOf(0, m.range.first - 50), m.range.first)
            value to AMOUNT_CONTEXT.containsMatchIn(before)
        }.toList()
        return (found.firstOrNull { it.second } ?: found.firstOrNull())?.first
    }

    /** "1,234.56", "1.234,56", "12,99", "12.99", "1 234" → a number. */
    fun number(raw: String): Double? {
        val s = raw.replace(" ", "").replace(" ", "")
        val lastComma = s.lastIndexOf(',')
        val lastDot = s.lastIndexOf('.')
        val normalised = when {
            lastComma >= 0 && lastDot >= 0 ->
                if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            lastComma >= 0 -> if (s.length - lastComma - 1 in 1..2) s.replace(',', '.') else s.replace(",", "")
            lastDot >= 0 -> if (s.length - lastDot - 1 in 1..2) s else s.replace(".", "")
            else -> s
        }
        return normalised.toDoubleOrNull()
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private const val MON = """(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?"""
    private val D_MON = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?$MON,?(?:\s+(\d{4}))?""", I)
    private val MON_D = Regex("""\b$MON\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s+(\d{4}))?""", I)
    private val NUMERIC = Regex("""\b(\d{1,2})[/.](\d{1,2})[/.](\d{4}|\d{2})\b""")
    private val ISO = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
    private val RELATIVE = Regex("""\b(today|tomorrow)\b""", I)

    private val DATE_CONTEXT = Regex("""due|renew|expir|ends?\b|ending|until|\bby\b|on or (after|about)|will be (taken|collected|charged|debited)|deliver|arriv|\bon\b|from|next (payment|bill|charge)|valid""", I)

    private data class Hit(val date: LocalDate, val at: Int, val context: Boolean)

    /**
     * The most relevant date in [text]: one after a word like "due", "renews" or "arriving", not before the
     * email arrived. Dates without a year are taken as the next one after [received].
     */
    fun date(text: String, received: LocalDate, kind: SuggestKind? = null): LocalDate? {
        val hits = mutableListOf<Hit>()
        fun add(at: Int, make: () -> LocalDate?) {
            val d = try { make() } catch (_: DateTimeException) { null } ?: return
            val before = text.substring(maxOf(0, at - 60), at)
            hits += Hit(d, at, DATE_CONTEXT.containsMatchIn(before))
        }
        D_MON.findAll(text).forEach { m ->
            add(m.range.first) { make(m.groupValues[3], month(m.groupValues[2]), m.groupValues[1].toInt(), received) }
        }
        MON_D.findAll(text).forEach { m ->
            add(m.range.first) { make(m.groupValues[3], month(m.groupValues[1]), m.groupValues[2].toInt(), received) }
        }
        NUMERIC.findAll(text).forEach { m ->
            val y = m.groupValues[3].let { if (it.length == 2) "20$it" else it }
            // Day first, as on Irish and UK bills.
            add(m.range.first) { LocalDate.of(y.toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt()) }
        }
        ISO.findAll(text).forEach { m ->
            add(m.range.first) { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        }
        if (kind == SuggestKind.DELIVERY || kind == SuggestKind.DELIVERED) {
            RELATIVE.findAll(text).forEach { m ->
                add(m.range.first) { if (m.value.equals("today", true)) received else received.plusDays(1) }
            }
        }
        // Dates in the past (e.g. "statement for 1 Oct to 30 Nov") aren't what you need to act on.
        val usable = hits.filter { !it.date.isBefore(received) && it.date.isBefore(received.plusYears(2)) }
        val best = usable.filter { it.context }.minByOrNull { it.at } ?: usable.minByOrNull { it.date }
        return best?.date
    }

    private fun month(name: String): Int = MONTHS.indexOf(name.lowercase().take(3)) + 1

    private fun make(year: String, month: Int, day: Int, received: LocalDate): LocalDate? {
        if (month !in 1..12) return null
        if (year.isNotEmpty()) return LocalDate.of(year.toInt(), month, day)
        var d = LocalDate.of(received.year, month, day)
        if (d.isBefore(received.minusDays(30))) d = d.plusYears(1)
        return d
    }

    /** Removes tags, styles and entities from an HTML email, leaving readable text. */
    fun stripHtml(html: String): String {
        var s = html
        s = s.replace(Regex("""(?is)<(style|script|head)[^>]*>.*?</\1>"""), " ")
        s = s.replace(Regex("""(?i)<br\s*/?>|</p>|</div>|</tr>|</h\d>|</li>"""), "\n")
        s = s.replace(Regex("""(?s)<[^>]+>"""), " ")
        s = s.replace("&nbsp;", " ").replace("&euro;", "€").replace("&pound;", "£").replace("&amp;", "&")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&rsquo;", "'")
        s = Regex("""&#(x?)([0-9a-fA-F]+);""").replace(s) { m ->
            val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isNotEmpty()) 16 else 10)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else " "
        }
        s = s.replace(Regex("""[ \t ‌​]+"""), " ").replace(Regex("""\s*\n\s*"""), "\n")
        return s.trim()
    }
}
