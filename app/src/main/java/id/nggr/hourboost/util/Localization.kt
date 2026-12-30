package id.nggr.hourboost.util

import android.content.Context
import android.content.res.Configuration
import id.nggr.hourboost.data.model.Language
import java.util.Locale

/** A context whose texts are in [language], whatever the phone is set to. */
fun Context.localized(language: Language): Context {
    val change = Configuration()
    change.fontScale = 0f // Means "not set". The default of 1 would undo the user's font size.
    change.setLocale(Locale.forLanguageTag(language.tag))
    return createConfigurationContext(change)
}
