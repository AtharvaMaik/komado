package mihon.domain.book.model

import kotlinx.serialization.Serializable

/**
 * A catalog of books. The password of one with a login is stored apart from it.
 *
 * @param searchTemplate address with `{searchTerms}` in it, or null when the catalog can't be searched.
 */
@Serializable
data class BookCatalog(
    val id: String,
    val name: String,
    val url: String,
    val searchTemplate: String? = null,
    val username: String? = null,
    val builtIn: Boolean = false,
) {
    companion object {
        val OceanOfPdf = BookCatalog(
            id = "oceanofpdf",
            name = "Ocean of PDF",
            url = "https://oceanofpdf.com/",
            searchTemplate = "https://oceanofpdf.com/?s={searchTerms}",
            builtIn = true,
        )

        val BuiltIn = listOf(
            OceanOfPdf,
            // Gutenberg's OpenSearch description is missing, so the template is set here
            BookCatalog(
                id = "gutenberg",
                name = "Project Gutenberg",
                url = "https://www.gutenberg.org/ebooks.opds/",
                searchTemplate = "https://www.gutenberg.org/ebooks/search.opds/?query={searchTerms}",
                builtIn = true,
            ),
            // Standard Ebooks only answers searches for signed in patrons, so there's no template
            BookCatalog(
                id = "standardebooks",
                name = "Standard Ebooks",
                url = "https://standardebooks.org/feeds/atom/new-releases",
                builtIn = true,
            ),
        )
    }
}
