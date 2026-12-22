package mihon.feature.books.components

import dev.icerock.moko.resources.StringResource
import mihon.domain.book.model.BookCatalogError
import tachiyomi.i18n.MR

val BookCatalogError.messageRes: StringResource
    get() = when (this) {
        BookCatalogError.Unreachable -> MR.strings.book_error_unreachable
        BookCatalogError.Timeout -> MR.strings.book_error_timeout
        BookCatalogError.Insecure -> MR.strings.book_error_insecure
        is BookCatalogError.Verification -> MR.strings.book_ocean_verification
        BookCatalogError.SourceChanged -> MR.strings.book_ocean_changed
        BookCatalogError.Login -> MR.strings.book_error_login
        BookCatalogError.NotFound -> MR.strings.book_error_not_found
        BookCatalogError.Server -> MR.strings.book_error_server
        BookCatalogError.NotACatalog -> MR.strings.book_error_not_catalog
        BookCatalogError.TooLarge -> MR.strings.book_error_too_large
        BookCatalogError.Storage -> MR.strings.book_error_storage
    }
