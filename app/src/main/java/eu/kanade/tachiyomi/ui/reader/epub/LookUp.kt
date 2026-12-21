package eu.kanade.tachiyomi.ui.reader.epub

import java.net.URLEncoder

/**
 * The address of [term] in the Wikipedia of [language], a tag such as `en-GB`, falling back to English.
 */
fun wikipediaUrl(language: String?, term: String): String {
    val primary = language?.substringBefore('-')?.substringBefore('_')?.lowercase()
    val edition = primary?.takeIf { it.length in 2..3 && it.all(Char::isLetter) && it != "und" } ?: "en"
    val query = URLEncoder.encode(term.trim(), "UTF-8")
    return "https://$edition.wikipedia.org/wiki/Special:Search?search=$query"
}

/** An entry of the selection menu handled by another app. */
data class OtherApp(val title: String, val packageName: String)

/**
 * The text processors worth listing beside the built-in entries: not those named like one of [titles] or like each
 * other, nor the app of one of [handled], which already has its own entry.
 */
fun distinctApps(apps: List<OtherApp>, titles: List<String>, handled: Set<String>): List<OtherApp> {
    val taken = titles.mapTo(mutableSetOf()) { it.lowercase() }
    return apps.filter { it.packageName !in handled && taken.add(it.title.lowercase()) }
}
