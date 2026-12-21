package mihon.domain.book.service

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder

/** Resolves [href] against [base], or null when the result isn't an http or https address. */
fun resolveBookUrl(base: String, href: String): String? {
    val link = href.trim()
    if (link.isEmpty()) return null
    return base.toHttpUrlOrNull()?.resolve(link)?.toString()
}

/** Like [resolveBookUrl], keeping the `{}` parts of a search template as they are. */
fun resolveSearchTemplate(base: String, template: String): String? {
    val braceStart = template.indexOf('{')
    if (braceStart < 0) return resolveBookUrl(base, template)
    val fixedPart = template.substring(0, braceStart)
    val resolved = if (fixedPart.isEmpty()) base else resolveBookUrl(base, fixedPart) ?: return null
    return resolved + template.substring(braceStart)
}

/** The address a catalog typed by the user stands for, or null when it isn't a web address. */
fun normalizeCatalogAddress(input: String): HttpUrl? {
    val address = input.trim()
    if (address.isEmpty() || address.any(Char::isWhitespace)) return null
    val withScheme = if ("://" in address) address else "https://$address"
    val url = withScheme.toHttpUrlOrNull() ?: return null
    // A login in the address would be stored and backed up along with it
    val hasLogin = url.username.isNotEmpty() || url.password.isNotEmpty()
    return url.takeUnless { hasLogin }
}

/**
 * Whether a catalog's login may be sent to [target]: only to the catalog's own host and port, and never over
 * plain http unless the catalog's own address is.
 */
fun isSameCatalogHost(catalog: HttpUrl, target: HttpUrl): Boolean {
    if (catalog.host != target.host) return false
    if (catalog.scheme == target.scheme) return catalog.port == target.port
    val isUpgrade = catalog.scheme == "http" && target.scheme == "https"
    return isUpgrade && catalog.port == 80 && target.port == 443
}

/**
 * Fills a search template, either OpenSearch's `{searchTerms}` or an OPDS 2 URI template such as `{?query}`.
 * Parameters other than the search term are left out, or set to the first page where one is required.
 */
fun expandSearchTemplate(template: String, searchTerm: String): String {
    val term = URLEncoder.encode(searchTerm.trim(), Charsets.UTF_8.name()).replace("+", "%20")
    var hasQuery = '?' in template.substringBefore('{')
    return templateExpression.replace(template) { match ->
        val expression = match.groupValues[1]
        val operator = expression.firstOrNull()?.takeIf { it == '?' || it == '&' }
        if (operator != null) {
            val names = expression.drop(1).split(',').map { it.trim().removeSuffix("*") }
            val name = names.firstOrNull { it in searchParameters } ?: return@replace ""
            val separator = if (hasQuery) "&" else "?"
            hasQuery = true
            "$separator$name=$term"
        } else {
            when (expression.removeSuffix("?").substringAfter(':')) {
                in searchParameters -> term
                "startPage", "startIndex" -> "1"
                "count" -> "30"
                else -> ""
            }
        }
    }
}

private val templateExpression = Regex("""\{([^}]*)\}""")
private val searchParameters = setOf("searchTerms", "query", "q")
