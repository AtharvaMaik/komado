package eu.kanade.tachiyomi.ui.reader.epub

import android.content.Context
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import tachiyomi.domain.font.model.CustomFont
import java.io.IOException

/**
 * Opens epubs with Readium, which reads them in place from their archive rather than extracting them.
 */
@Inject
class EpubPublicationOpener(
    private val context: Context,
) {

    /**
     * Opens the epub [file], whose pages can also use [fonts]. The caller closes the returned publication.
     */
    suspend fun open(file: UniFile, fonts: List<CustomFont> = emptyList()): Publication = withContext(Dispatchers.IO) {
        val url = file.uri.toAbsoluteUrl() ?: error("Invalid book location ${file.uri}")
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(context.contentResolver, httpClient)
        val publicationOpener = PublicationOpener(
            DefaultPublicationParser(context, httpClient, assetRetriever, pdfFactory = null),
        )
        val asset = assetRetriever.retrieve(url, MediaType.EPUB)
            .getOrElse { throw IOException(it.message) }
        publicationOpener
            .open(
                asset = asset,
                allowUserInteraction = false,
                onCreatePublication = { container = ContainerWithFonts(container, fonts) },
            )
            .getOrElse {
                asset.close()
                throw IOException(it.message)
            }
    }
}
