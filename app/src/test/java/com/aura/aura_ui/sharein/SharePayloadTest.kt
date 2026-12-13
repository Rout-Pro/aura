package com.aura.aura_ui.sharein

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19 share-to-Iris (Team J): parse rules for untrusted share intents. */
class SharePayloadTest {

    private fun send(
        mime: String? = "text/plain",
        text: String? = null,
        subject: String? = null,
        streams: List<String> = emptyList(),
        action: String? = "android.intent.action.SEND",
    ) = SharePayloadParser.parse(RawShare(action, mime, text, subject, streams), nowEpochMs = 1L)

    @Test
    fun `plain text share`() {
        val item = send(text = "Kal meeting 10 baje hai")!!
        assertEquals(SharedKind.TEXT, item.kind)
        assertEquals("Kal meeting 10 baje hai", item.text)
        assertTrue(item.links.isEmpty())
    }

    @Test
    fun `link only share is a link`() {
        val item = send(text = "https://example.com/news?id=5")!!
        assertEquals(SharedKind.LINK, item.kind)
        assertEquals(listOf("https://example.com/news?id=5"), item.links)
    }

    @Test
    fun `link with long caption stays text and keeps the link`() {
        val caption = "Yeh wala article padhna, bahut kaam ka hai. ".repeat(4)
        val item = send(text = "$caption https://example.com/a")!!
        assertEquals(SharedKind.TEXT, item.kind)
        assertEquals(listOf("https://example.com/a"), item.links)
    }

    @Test
    fun `single photo share`() {
        val item = send(mime = "image/jpeg", streams = listOf("content://media/1"))!!
        assertEquals(SharedKind.IMAGE, item.kind)
        assertTrue(item.hasImage)
    }

    @Test
    fun `multiple photos share`() {
        val item = send(
            mime = "image/*",
            streams = listOf("content://media/1", "content://media/2"),
            action = "android.intent.action.SEND_MULTIPLE",
        )!!
        assertEquals(SharedKind.IMAGES, item.kind)
        assertEquals(2, item.streamUris.size)
    }

    @Test
    fun `photo with caption is mixed`() {
        val item = send(
            mime = "image/png",
            text = "yeh dekho",
            streams = listOf("content://media/9"),
        )!!
        assertEquals(SharedKind.MIXED, item.kind)
        assertTrue(item.hasImage)
    }

    @Test
    fun `empty and wrong-action shares are rejected`() {
        assertNull(send(text = "   "))
        assertNull(send())
        assertNull(send(text = "hi", action = "android.intent.action.VIEW"))
        assertNull(send(text = "hi", action = null))
    }

    @Test
    fun `http stream uris are not treated as files`() {
        // A "stream" pointing at the internet is a link, not a granted file.
        assertNull(send(mime = "image/jpeg", streams = listOf("https://evil.example/x.jpg")))
    }

    @Test
    fun `streams are deduped and capped`() {
        val streams = (1..15).map { "content://media/$it" } + "content://media/1"
        val item = send(
            mime = "image/*",
            streams = streams,
            action = "android.intent.action.SEND_MULTIPLE",
        )!!
        assertEquals(SharedItem.MAX_STREAMS, item.streamUris.size)
        assertEquals(item.streamUris.distinct(), item.streamUris)
    }

    @Test
    fun `long text is capped and flagged`() {
        val item = send(text = "a".repeat(SharedItem.MAX_TEXT_CHARS + 500))!!
        assertEquals(SharedItem.MAX_TEXT_CHARS, item.text!!.length)
        assertTrue(item.textTruncated)
    }

    @Test
    fun `preview never dumps the whole payload`() {
        val item = send(subject = "Subject line", text = "x".repeat(5_000))!!
        assertEquals("Subject line", item.preview())
        assertFalse(item.preview().length > 120)
    }

    @Test
    fun `html to text strips scripts and tags`() {
        val text = ShareActions.htmlToText(
            "<html><head><style>.a{}</style><script>alert(1)</script></head>" +
                "<body><h1>Headline</h1><p>Body &amp; more</p></body></html>",
        )
        assertEquals("Headline Body & more", text)
    }
}
