package tachiyomi.domain.annotation.service

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * What a location's JSON says about the place it marks. [progression] is how far into the book it is, from 0 to 1.
 */
data class BookPlace(
    val quote: String? = null,
    val sectionTitle: String? = null,
    val progression: Double = 0.0,
)

/** Reads a Readium locator. One that can't be read is a place at the start of the book with nothing to show. */
fun parseBookPlace(locator: String): BookPlace {
    val root = runCatching { Json.parseToJsonElement(locator) as? JsonObject }.getOrNull() ?: return BookPlace()
    val text = root["text"] as? JsonObject
    val locations = root["locations"] as? JsonObject
    return BookPlace(
        quote = text?.get("highlight").stringOrNull(),
        sectionTitle = root["title"].stringOrNull(),
        progression = (locations?.get("totalProgression") as? JsonPrimitive)?.doubleOrNull ?: 0.0,
    )
}

private fun Any?.stringOrNull(): String? {
    return (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
}
