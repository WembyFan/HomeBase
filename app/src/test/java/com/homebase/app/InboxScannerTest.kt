package com.homebase.app

import com.homebase.app.data.HomeData
import com.homebase.app.data.SuggestKind
import com.homebase.app.email.InboxScanner
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetupTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.util.Date
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart

/** Runs the inbox scan against a throwaway local IMAP server. */
class InboxScannerTest {
    private lateinit var mail: GreenMail
    private val user = "me@example.com"
    private val pass = "abcdabcdabcdabcd"

    @Before
    fun start() {
        mail = GreenMail(ServerSetupTest.SMTP_IMAP)
        mail.start()
        mail.setUser(user, user, pass)
    }

    @After
    fun stop() = mail.stop()

    private fun deliver(from: String, subject: String, html: String? = null, text: String? = null) {
        val m = MimeMessage(Session.getInstance(Properties()))
        m.setFrom(InternetAddress(from))
        m.setRecipient(Message.RecipientType.TO, InternetAddress(user))
        m.subject = subject
        m.sentDate = Date()
        if (html != null && text == null) {
            m.setContent(html, "text/html; charset=utf-8")
        } else if (html != null) {
            val mp = MimeMultipart("alternative")
            mp.addBodyPart(MimeBodyPart().apply { setText(text, "utf-8") })
            mp.addBodyPart(MimeBodyPart().apply { setContent(html, "text/html; charset=utf-8") })
            m.setContent(mp)
        } else {
            m.setText(text ?: "", "utf-8")
        }
        m.saveChanges()
        mail.getManagers().imapHostManager.getInbox(mail.getManagers().userManager.getUser(user)).store(m)
    }

    @Test
    fun loginCheckTellsARefusedPasswordFromAMissingServer() {
        val server = InboxScanner.Server(host = "127.0.0.1", port = ServerSetupTest.IMAP.port, ssl = false)
        InboxScanner.check(user, pass, server)
        assertTrue(assertThrows(InboxScanner.ScanError::class.java) { InboxScanner.check(user, "wrongwrongwrong", server) }.rejected)
        mail.stop()
        assertFalse(assertThrows(InboxScanner.ScanError::class.java) { InboxScanner.check(user, pass, server) }.rejected)
    }

    @Test
    fun scansOnlyRelevantMailAndBuildsSuggestions() {
        val today = LocalDate.now()
        deliver("Electric Ireland <noreply@electricireland.ie>", "Your bill is ready", html = "<p>Amount due: <b>&euro;84.20</b></p>")
        deliver("Netflix <info@account.netflix.com>", "Your Netflix payment receipt", text = "Total €12.99", html = "<p>Total €12.99</p>")
        deliver("Friend <friend@example.com>", "Pints on Friday?", text = "Usual place")
        deliver("Shop <deals@shop.ie>", "Black Friday: 50% off a Premium subscription", text = "Big sale")
        deliver(
            "Zalando <info@service-mail.zalando.ie>", "Thanks for your order",
            html = """<script type="application/ld+json">{"@type": "ParcelDelivery", "expectedArrivalUntil": "${today.plusDays(2)}",
                "partOfOrder": {"@type": "Order", "orderStatus": "OrderInTransit", "merchant": {"name": "Zalando"}}}</script><p>Thanks!</p>""",
        )

        val server = InboxScanner.Server(host = "127.0.0.1", port = ServerSetupTest.IMAP.port, ssl = false)
        val mails = InboxScanner.fetch(user, pass, today.minusDays(5), server)
        // The server-side subject search leaves out the personal email; the promo is fetched but not suggested.
        assertEquals(4, mails.size)

        val (data, added) = InboxScanner.intake(HomeData(), mails, today)
        assertEquals(setOf("Electric Ireland", "Netflix"), added.map { it.name }.toSet())
        val bill = added.first { it.name == "Electric Ireland" }
        assertEquals(SuggestKind.BILL, bill.kind)
        assertEquals(84.20, bill.amount!!, 0.001)
        assertEquals(12.99, added.first { it.name == "Netflix" }.amount!!, 0.001)
        assertEquals(4, data.seenEmail.size)
        // The order email's embedded delivery details are read even though its subject says nothing about shipping.
        assertEquals(today.plusDays(2), data.deliveries.single { it.from == "Zalando" }.expected)
        assertEquals(setOf("Suggested bill: Electric Ireland", "Suggested subscription: Netflix", "Promotion", "On the way: Zalando"), data.scanLog.map { it.outcome }.toSet())

        // A second scan finds nothing new.
        val again = InboxScanner.intake(data, InboxScanner.fetch(user, pass, today.minusDays(5), server), today)
        assertTrue(again.second.isEmpty())
        assertEquals(4, again.first.scanLog.size)
    }

    @Test(expected = InboxScanner.ScanError::class)
    fun wrongPasswordIsExplained() {
        InboxScanner.fetch(user, "wrong", LocalDate.now(), InboxScanner.Server(host = "127.0.0.1", port = ServerSetupTest.IMAP.port, ssl = false))
    }
}
