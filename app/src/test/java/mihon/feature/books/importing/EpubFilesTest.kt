package mihon.feature.books.importing

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.ByteArrayOutputStream

class EpubFilesTest {

    private val privateDirectories = listOf("/data/user/0/app.mihonz", "/data/user_de/0/app.mihonz")
        .map { it.replace("/", java.io.File.separator) }

    private fun isPrivate(path: String) = isPrivatePath(path.replace("/", java.io.File.separator), privateDirectories)

    @Test
    fun `the app's own data is private`() {
        isPrivate("/data/user/0/app.mihonz/databases/tachiyomi.db").shouldBeTrue()
        isPrivate("/data/user_de/0/app.mihonz").shouldBeTrue()
        isPrivate("/data/user/0/app.mihonz.other/book.epub").shouldBeFalse()
        isPrivate("/storage/emulated/0/Download/book.epub").shouldBeFalse()
    }

    @Test
    fun `the app's own providers are refused in any profile`() {
        isOwnAuthority("app.mihonz.provider", "app.mihonz").shouldBeTrue()
        isOwnAuthority("10@app.mihonz.provider", "app.mihonz").shouldBeTrue()
        isOwnAuthority("app.mihonzz.provider", "app.mihonz").shouldBeFalse()
        isOwnAuthority("com.android.providers.downloads.documents", "app.mihonz").shouldBeFalse()
    }

    @Test
    fun `copying stops past the size limit`() {
        val output = ByteArrayOutputStream()
        copyAtMost(ByteArray(10).inputStream(), output, maxBytes = 10) {}
        output.size() shouldBe 10

        assertThrows<TooLargeException> {
            copyAtMost(ByteArray(11).inputStream(), ByteArrayOutputStream(), maxBytes = 10) {}
        }
    }

    private class Node(val name: String, val children: List<Node>? = null)

    private fun find(root: Node, maxDepth: Int = 2, maxFiles: Int = 10): List<String> {
        return findEpubFiles(
            root = root,
            maxDepth = maxDepth,
            maxFiles = maxFiles,
            children = { it.children.orEmpty() },
            isDirectory = { it.children != null },
            name = { it.name },
        ).map { it.name }
    }

    @Test
    fun `finds epubs in subfolders down to the depth limit`() {
        val tree = Node(
            "root",
            listOf(
                Node("b.EPUB"),
                Node("notes.txt"),
                Node(".hidden.epub"),
                Node(".trash", listOf(Node("deleted.epub"))),
                Node("a", listOf(Node("c.epub"), Node("deeper", listOf(Node("d.epub"), Node("e", listOf()))))),
                Node("z", listOf(Node("y", listOf(Node("x", listOf(Node("too deep.epub"))))))),
            ),
        )

        find(tree) shouldBe listOf("c.epub", "d.epub", "b.EPUB")
        find(tree, maxFiles = 1) shouldBe listOf("c.epub")
    }
}
