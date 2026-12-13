package com.aura.aura_ui.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Screen par kya hai" from a fresh tree: honest summary, password values
 * absent by construction, and a signature that changes when the screen does.
 */
class ScreenSummaryTest {

    private fun element(
        text: String? = null,
        desc: String? = null,
        top: Int = 0,
        left: Int = 0,
        clickable: Boolean = false,
        editable: Boolean = false,
        checkable: Boolean = false,
        checked: Boolean = false,
        scrollable: Boolean = false,
        password: Boolean = false,
    ) = UIElementData(
        text = text,
        contentDescription = desc,
        bounds = BoundsData(left, top, left + 200, top + 60, left + 100, top + 30, 200, 60),
        className = "android.widget.TextView",
        isClickable = clickable,
        isScrollable = scrollable,
        isEditable = editable,
        isEnabled = true,
        isFocused = false,
        actions = emptyList(),
        packageName = "com.example.app",
        viewId = null,
        isCheckable = checkable,
        isChecked = checked,
        isPassword = password,
    )

    private fun chatScreen() = listOf(
        element(text = "Chats", top = 100),
        element(text = "Rahul: kal milte hain", top = 300),
        element(text = "Search", top = 200, clickable = true),
        element(desc = "New chat", top = 1800, clickable = true),
        element(text = "Message", top = 2000, editable = true),
        element(text = "Chats list", top = 250, scrollable = true),
    )

    @Test
    fun `summary names app headline texts and buttons`() {
        val d = ScreenSummary.describe(chatScreen(), "com.example.app", "WhatsApp", 1_000L)
        assertEquals("Chats", d.headline)
        assertTrue(d.buttons.contains("Search"))
        assertTrue(d.fields.contains("Message"))
        assertTrue(d.scrollable)
        assertFalse(d.thinTree)
        val spoken = d.spokenSummary()
        assertTrue(spoken.contains("WhatsApp"))
        assertTrue(spoken.contains("Rahul"))
    }

    @Test
    fun `password field is named never valued`() {
        val elements = chatScreen() + element(
            text = null, desc = "Password", top = 900, editable = true, password = true,
        )
        val d = ScreenSummary.describe(elements, "com.example.app", "App", 1_000L)
        assertTrue(d.passwordFieldPresent)
        assertTrue(d.fields.contains("Password"))
        assertTrue(d.spokenSummary().contains("password"))
    }

    @Test
    fun `thin tree admits it cannot describe the screen`() {
        val d = ScreenSummary.describe(
            listOf(element(desc = "Play", top = 900, clickable = true)),
            "com.game.app", "Game", 1_000L,
        )
        assertTrue(d.thinTree)
        assertTrue(d.spokenSummary().contains("photo"))
    }

    @Test
    fun `signature changes when content changes and is stable when it does not`() {
        val before = ScreenSummary.signature("com.example.app", chatScreen())
        val same = ScreenSummary.signature("com.example.app", chatScreen())
        val after = ScreenSummary.signature(
            "com.example.app",
            chatScreen() + element(text = "Settings", top = 500, clickable = true),
        )
        val otherApp = ScreenSummary.signature("com.other.app", chatScreen())
        assertEquals(before, same)
        assertNotEquals(before, after)
        assertNotEquals(before, otherApp)
    }

    @Test
    fun `toggle state is part of the summary and the signature`() {
        val on = listOf(element(text = "Wi-Fi", top = 100, checkable = true, checked = true))
        val off = listOf(element(text = "Wi-Fi", top = 100, checkable = true, checked = false))
        val d = ScreenSummary.describe(on, "com.android.settings", "Settings", 1_000L)
        assertEquals(listOf("Wi-Fi: on"), d.toggles)
        assertNotEquals(
            ScreenSummary.signature("com.android.settings", on),
            ScreenSummary.signature("com.android.settings", off),
        )
    }
}
