package mihon.domain.book.service

import mihon.domain.book.model.BookCatalog
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The `Authorization` header to send with a request for [url], or null when the login doesn't belong there. */
fun bookAuthorization(catalog: BookCatalog, password: String?, url: String): String? {
    val username = catalog.username ?: return null
    val catalogUrl = catalog.url.toHttpUrlOrNull() ?: return null
    val target = url.toHttpUrlOrNull() ?: return null
    if (!isSameCatalogHost(catalogUrl, target)) return null
    return Credentials.basic(username, password.orEmpty(), Charsets.UTF_8)
}
