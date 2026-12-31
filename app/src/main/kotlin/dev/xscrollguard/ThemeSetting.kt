package dev.xscrollguard

/** The in-app theme. Light until chosen, whatever the phone's own theme is. */
enum class ThemeSetting(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("Same as phone"),
    ;

    fun isDark(phoneDark: Boolean): Boolean = when (this) {
        LIGHT -> false
        DARK -> true
        SYSTEM -> phoneDark
    }

    companion object {
        fun of(stored: String?): ThemeSetting = entries.firstOrNull { it.name == stored } ?: LIGHT
    }
}
