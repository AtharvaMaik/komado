package mihon.domain.book.model

/** Why a catalog couldn't be read, in the terms the reader is told. */
sealed interface BookCatalogError {
    data object Unreachable : BookCatalogError
    data object Timeout : BookCatalogError
    data object Insecure : BookCatalogError
    data object Login : BookCatalogError
    data class Verification(val url: String) : BookCatalogError
    data object SourceChanged : BookCatalogError
    data object NotFound : BookCatalogError
    data object Server : BookCatalogError
    data object NotACatalog : BookCatalogError
    data object TooLarge : BookCatalogError
    data object Storage : BookCatalogError
}

class BookCatalogException(val error: BookCatalogError, cause: Throwable? = null) :
    Exception(error::class.simpleName, cause)
