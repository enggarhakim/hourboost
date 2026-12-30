package id.nggr.hourboost.data.model

enum class ThemeMode { LIGHT, DARK, OLED }

/** The color used for commands, headings and highlighted text. */
enum class Accent { RED, BLUE, GREEN, AMBER, PINK, VIOLET, MONO }

/** The languages of the app. The choice is the user's own and does not follow the phone. */
enum class Language(val tag: String, val label: String) {
    ENGLISH("en", "English"),
    INDONESIAN("id", "Bahasa Indonesia"),
}
