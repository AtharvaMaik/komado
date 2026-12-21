package mihon.domain.book.model

/** Why a catalog couldn't be read, in the terms the reader is told. */
enum class BookCatalogError {
    Unreachable,
    Timeout,
    Insecure,
    Login,
    NotFound,
    Server,
    NotACatalog,
    TooLarge,
    Storage,
}

class BookCatalogException(val error: BookCatalogError, cause: Throwable? = null) : Exception(error.name, cause)
