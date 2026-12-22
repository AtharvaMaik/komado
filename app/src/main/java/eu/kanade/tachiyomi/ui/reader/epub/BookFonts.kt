package eu.kanade.tachiyomi.ui.reader.epub

import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.data.Container
import org.readium.r2.shared.util.file.FileResource
import org.readium.r2.shared.util.resource.Resource
import tachiyomi.domain.font.model.CustomFont

/** Where the pages of a book find the reader's own fonts. Readium asks the book for anything under this host. */
private const val FONTS_PATH = "mihonz-fonts/"
private const val FONTS_URL = "https://readium_package/$FONTS_PATH"

@OptIn(ExperimentalReadiumApi::class)
val CustomFont.family: FontFamily
    get() = FontFamily("MihonzFont$id")

val CustomFont.url: Url
    get() = Url("$FONTS_URL${file.name}")!!

/** The files of [book] and, for its pages to load, those of [fonts]. */
class ContainerWithFonts(
    private val book: Container<Resource>,
    fonts: List<CustomFont>,
) : Container<Resource> by book {
    private val filesByUrl = fonts.associate { "$FONTS_PATH${it.file.name}" to it.file }

    override fun get(url: Url): Resource? {
        val path = url.toString().substringAfterLast('/').let { "$FONTS_PATH$it" }
        val font = filesByUrl[path]?.takeIf { url.toString().endsWith(path) && it.isFile }
        return font?.let(::FileResource) ?: book[url]
    }
}
