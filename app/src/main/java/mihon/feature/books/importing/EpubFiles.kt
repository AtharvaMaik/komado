package mihon.feature.books.importing

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Whether [path], already canonical, is one of the app's own [privateDirectories] or inside one. */
fun isPrivatePath(path: String, privateDirectories: List<String>): Boolean {
    return path.startsWith("/proc/") ||
        privateDirectories.any { path == it || path.startsWith(it + File.separator) }
}

/** Whether [authority] belongs to one of the providers of the app [packageName], in any user profile. */
fun isOwnAuthority(authority: String, packageName: String): Boolean {
    val name = authority.substringAfterLast('@')
    return name == packageName || name.startsWith("$packageName.")
}

class TooLargeException : IOException()

/** Copies [input] to [output], giving up past [maxBytes]. [onChunk] runs between chunks and may throw to stop. */
fun copyAtMost(input: InputStream, output: OutputStream, maxBytes: Long, onChunk: () -> Unit) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var copied = 0L
    while (true) {
        onChunk()
        val read = input.read(buffer)
        if (read < 0) return
        copied += read
        if (copied > maxBytes) throw TooLargeException()
        output.write(buffer, 0, read)
    }
}

/**
 * The epub files in [root] and up to [maxDepth] folders below it, at most [maxFiles] of them. Hidden entries are
 * skipped. [children] lists a folder.
 */
fun <T> findEpubFiles(
    root: T,
    maxDepth: Int,
    maxFiles: Int,
    children: (T) -> List<T>,
    isDirectory: (T) -> Boolean,
    name: (T) -> String,
): List<T> {
    val found = ArrayList<T>()

    fun search(folder: T, depth: Int) {
        children(folder)
            .map { it to name(it) }
            .filterNot { (_, entryName) -> entryName.startsWith('.') }
            .sortedBy { (_, entryName) -> entryName.lowercase() }
            .forEach { (entry, entryName) ->
                if (found.size >= maxFiles) return
                if (isDirectory(entry)) {
                    if (depth < maxDepth) search(entry, depth + 1)
                } else if (entryName.endsWith(".epub", ignoreCase = true)) {
                    found.add(entry)
                }
            }
    }

    search(root, 0)
    return found
}
