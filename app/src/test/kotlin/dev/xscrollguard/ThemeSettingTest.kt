package dev.xscrollguard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Intent: the redesign as approved. The app opens light, even on a dark phone, until told otherwise. */
class ThemeSettingTest {
    @Test
    fun `nothing stored is light on a dark phone`() {
        assertFalse(ThemeSetting.of(null).isDark(phoneDark = true))
    }

    @Test
    fun `each choice decides the theme of screens and card`() {
        // Phone light, then phone dark.
        fun seen(theme: ThemeSetting) = listOf(false, true).map(theme::isDark)

        assertEquals(listOf(false, false), seen(ThemeSetting.of("LIGHT")))
        assertEquals(listOf(true, true), seen(ThemeSetting.of("DARK")))
        assertEquals(listOf(false, true), seen(ThemeSetting.of("SYSTEM")))
    }
}
