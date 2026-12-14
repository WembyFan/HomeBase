package com.homebase.app.email

import com.homebase.app.data.HomeData
import com.homebase.app.data.ScanEntry
import com.homebase.app.data.SuggestKind
import com.homebase.app.data.Suggestion
import com.sun.mail.iap.Argument
import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import com.sun.mail.imap.protocol.IMAPResponse
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Properties
import javax.mail.AuthenticationFailedException
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.search.AndTerm
import javax.mail.search.ComparisonTerm
import javax.mail.search.OrTerm
import javax.mail.search.ReceivedDateTerm
import javax.mail.search.SearchTerm
import javax.mail.search.SubjectTerm

/**
 * Reads your Gmail inbox over IMAP with an app password. Gmail's own search picks the candidates
 * (its Purchases category plus subject words); only likely emails have their body downloaded.
 */
object InboxScanner {

    data class Server(val host: String = "imap.gmail.com", val port: Int = 993, val ssl: Boolean = true)

    /** [rejected]: Gmail refused the address and app password, as opposed to a connection problem. */
    class ScanError(message: String, val rejected: Boolean = false) : Exception(message)

    data class Mail(val key: String, val email: EmailClassifier.Email)

    private const val LOG_SIZE = 500

    /** Every form is listed because Gmail matches whole words: "renew" doesn't find "renewal". */
    private val SUBJECT_WORDS = listOf(
        "bill", "bills", "billing", "invoice", "invoices", "receipt", "receipts", "statement", "payment", "payments",
        "subscription", "subscriptions", "membership", "renew", "renews", "renewal", "renewing", "renewed",
        "trial", "policy", "insurance", "premium", "direct debit", "your plan", "motor tax", "licence", "license",
        "order", "dispatched", "shipped", "on its way", "out for delivery", "delivery", "delivered", "parcel",
    )

    private val MAY_HAVE_MARKUP = Regex("""\border\b|purchase|shipment|deliver|parcel|package""", RegexOption.IGNORE_CASE)

    /** Logs in and straight out again, to prove the address and app password work. */
    fun check(address: String, appPassword: String, server: Server = Server()) {
        val store = connect(address, appPassword, server)
        runCatching { store.close() }
    }

    /** Fetches emails received since [since], newest [limit] only, oldest first. */
    fun fetch(address: String, appPassword: String, since: LocalDate, server: Server = Server(), limit: Int = 500): List<Mail> {
        val store = connect(address, appPassword, server)
        try {
            val inbox = store.getFolder("INBOX") as IMAPFolder
            inbox.open(Folder.READ_ONLY)
            try {
                val found = if (store.hasCapability("X-GM-EXT-1")) gmailSearch(inbox, gmailQuery(since)) else inbox.search(standardSearch(since))
                inbox.fetch(found, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
                val newest = found.sortedByDescending { it.receivedDate ?: it.sentDate ?: Date(0) }.take(limit).reversed()
                return newest.mapNotNull(::toMail)
            } finally {
                runCatching { inbox.close(false) }
            }
        } finally {
            runCatching { store.close() }
        }
    }

    private fun connect(address: String, appPassword: String, server: Server): IMAPStore {
        val protocol = if (server.ssl) "imaps" else "imap"
        val props = Properties().apply {
            put("mail.$protocol.connectiontimeout", "15000")
            put("mail.$protocol.timeout", "30000")
            if (server.ssl) put("mail.imaps.ssl.checkserveridentity", "true")
        }
        val store = Session.getInstance(props).getStore(protocol) as IMAPStore
        try {
            store.connect(server.host, server.port, address, appPassword)
        } catch (e: AuthenticationFailedException) {
            throw ScanError("Gmail didn't accept that address and app password. The app password is the 16 letters Google showed you, not your normal password.", rejected = true)
        } catch (e: Exception) {
            throw ScanError("Couldn't reach Gmail: ${e.message ?: e.javaClass.simpleName}. Check your connection and try again.")
        }
        return store
    }

    private fun gmailQuery(since: LocalDate): String {
        val words = SUBJECT_WORDS.joinToString(" OR ") { "\"$it\"" }
        return "after:${since.format(DateTimeFormatter.ofPattern("yyyy/MM/dd"))} (category:purchases OR subject:($words))"
    }

    /** SEARCH X-GM-RAW: runs [query] exactly as Gmail's own search box would. */
    private fun gmailSearch(folder: IMAPFolder, query: String): Array<Message> {
        val numbers = folder.doCommand { p ->
            val responses = p.command("SEARCH", Argument().apply { writeAtom("X-GM-RAW"); writeString(query) })
            val numbers = mutableListOf<Int>()
            for (i in responses.indices) {
                val r = responses[i] as? IMAPResponse ?: continue
                if (!r.keyEquals("SEARCH")) continue
                generateSequence { r.readNumber().takeIf { it != -1 } }.forEach(numbers::add)
                responses[i] = null
            }
            p.notifyResponseHandlers(responses)
            p.handleResult(responses.last())
            numbers.toIntArray()
        } as IntArray
        return folder.getMessages(numbers)
    }

    private fun standardSearch(since: LocalDate): SearchTerm {
        val sinceDate = Date.from(since.atStartOfDay(ZoneId.systemDefault()).toInstant())
        val subjects: Array<SearchTerm> = SUBJECT_WORDS.map { SubjectTerm(it) }.toTypedArray()
        return AndTerm(ReceivedDateTerm(ComparisonTerm.GE, sinceDate), OrTerm(subjects))
    }

    private fun toMail(m: Message): Mail? = runCatching {
        val from = (m.from?.firstOrNull() as? InternetAddress)?.let { a ->
            if (a.personal.isNullOrBlank()) a.address else "${a.personal} <${a.address}>"
        } ?: m.from?.firstOrNull()?.toString().orEmpty()
        val subject = m.subject.orEmpty()
        val received = (m.receivedDate ?: m.sentDate ?: Date()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
        val key = "m:" + ((m as? MimeMessage)?.messageID ?: "$from|$subject|$received")
        val headers = EmailClassifier.Email(from, subject, "", received)
        val worthReading = EmailClassifier.classify(headers) != null || MAY_HAVE_MARKUP.containsMatchIn(subject)
        Mail(key, if (worthReading) withBody(headers, m) else headers)
    }.getOrNull()

    private fun withBody(headers: EmailClassifier.Email, m: Message): EmailClassifier.Email {
        val parts = mutableMapOf<String, String>()
        collectText(m, parts)
        val html = parts["html"].orEmpty()
        val text = parts["plain"] ?: Parse.stripHtml(html)
        return headers.copy(body = text.take(8000), markup = Markup.read(html))
    }

    /** First plain-text and first HTML part, skipping attachments. */
    private fun collectText(p: Part, into: MutableMap<String, String>, depth: Int = 0) {
        if (depth > 6 || Part.ATTACHMENT.equals(p.disposition, ignoreCase = true)) return
        val content = p.content
        when {
            content is Multipart -> for (i in 0 until content.count) collectText(content.getBodyPart(i), into, depth + 1)
            content !is String -> Unit
            p.isMimeType("text/plain") -> into.putIfAbsent("plain", content)
            p.isMimeType("text/html") -> into.putIfAbsent("html", content)
        }
    }

    /** Runs fetched mail through the classifier and logs each decision. Returns the new data and what was suggested. */
    fun intake(d: HomeData, mails: List<Mail>, today: LocalDate): Pair<HomeData, List<Suggestion>> {
        val receipts = receiptDates(mails)
        var data = d
        val added = mutableListOf<Suggestion>()
        val log = mutableListOf<ScanEntry>()
        for (mail in mails.filter { it.key !in d.seenEmail }) {
            val r = EmailIntake.apply(data, mail.key, mail.email, "inbox", today, receipts)
            data = r.data
            r.suggestion?.let { s -> added.removeAll { it.name.equals(s.name, true) }; added += s }
            log += ScanEntry(mail.email.received, mail.email.from, mail.email.subject, r.outcome)
        }
        return data.copy(scanLog = (data.scanLog + log).takeLast(LOG_SIZE)) to added
    }

    private fun receiptDates(mails: List<Mail>): Map<String, List<LocalDate>> = mails
        .mapNotNull { m -> EmailClassifier.classify(m.email)?.let { it to m.email.received } }
        .filter { (f, _) -> f.kind == SuggestKind.SUBSCRIPTION || f.kind == SuggestKind.BILL }
        .groupBy({ (f, _) -> f.name.lowercase() }, { (_, received) -> received })
}
