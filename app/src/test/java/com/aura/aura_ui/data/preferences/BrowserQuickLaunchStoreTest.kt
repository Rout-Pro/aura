package com.aura.aura_ui.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

/** Quick Launch routing: the toggle's one real effect on the Browser pill. */
class BrowserQuickLaunchStoreTest {

    @Test
    fun `quick launch on opens the browser directly`() {
        assertEquals(BrowserLaunchAction.OPEN_DIRECTLY, browserLaunchAction(true))
    }

    @Test
    fun `quick launch off shows the sheet first`() {
        assertEquals(BrowserLaunchAction.SHOW_SHEET, browserLaunchAction(false))
    }
}
