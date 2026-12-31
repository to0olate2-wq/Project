package app.falak.player.data

import java.util.Locale

/** A language code as Android's Locale: "ar", "ara", "pt-BR" or "pt_BR"; one with no language when it is none of these. */
fun localeOf(code: String): Locale = Locale.forLanguageTag(code.trim().replace('_', '-'))

/** "ara" → "Arabic", in [shownIn]'s words; what isn't a language as it is written. */
fun languageNameOf(code: String, shownIn: Locale = Locale.getDefault()): String =
    localeOf(code).getDisplayLanguage(shownIn).ifBlank { code }
