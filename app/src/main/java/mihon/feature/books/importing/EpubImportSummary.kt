package mihon.feature.books.importing

/** Why a file didn't end up in the library. */
enum class EpubImportError {
    NotEpub,
    Damaged,
    Protected,
    TooLarge,
    Unreadable,
    NoFolder,
    Failed,
}

data class FailedEpub(val name: String, val error: EpubImportError)

/** How an import of several books went. */
data class EpubImportSummary(
    val added: Int = 0,
    val alreadyThere: Int = 0,
    val failed: List<FailedEpub> = emptyList(),
) {
    val total: Int get() = added + alreadyThere + failed.size

    fun withImported(wasThere: Boolean): EpubImportSummary {
        return if (wasThere) copy(alreadyThere = alreadyThere + 1) else copy(added = added + 1)
    }

    fun withFailure(name: String, error: EpubImportError): EpubImportSummary {
        return copy(failed = failed + FailedEpub(name, error))
    }
}
