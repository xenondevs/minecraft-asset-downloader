package xyz.xenondevs.downloader

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import xyz.xenondevs.downloader.util.IOUtils
import java.io.Closeable
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.outputStream

internal class AssetOutput(
    private val directory: Path?,
    private val downloadDirectory: Path,
    file: Path?
) : Closeable {
    
    private val zip: ZipArchiveOutputStream? = file?.let { ZipArchiveOutputStream(it.createParentDirectories()) }
    private val names = HashSet<String>()
    
    fun write(name: String, source: ZipFile, entry: ZipArchiveEntry) {
        if (!addName(name))
            return
        
        if (directory != null) {
            val file = resolve(directory, name).createParentDirectories()
            source.getInputStream(entry).use { input -> file.outputStream().use(input::copyTo) }
        }
        
        if (zip != null) {
            val rawEntry = ZipArchiveEntry(name).apply {
                method = entry.method
                crc = entry.crc
                size = entry.size
                compressedSize = entry.compressedSize
                time = entry.time
            }
            source.getRawInputStream(entry).use { zip.addRawArchiveEntry(rawEntry, it) }
        }
    }
    
    suspend fun write(name: String, sha1: String, download: suspend (Path) -> Unit) {
        val file = resolve(downloadDirectory, name)
        if (!file.exists() || IOUtils.getFileHash(file, "SHA1") != sha1)
            download(file)
        
        if (addName(name) && zip != null) {
            zip.putArchiveEntry(ZipArchiveEntry(name))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeArchiveEntry()
        }
    }
    
    private fun resolve(directory: Path, name: String): Path {
        val file = directory.resolve(name)
        if (!file.toAbsolutePath().normalize().startsWith(directory.toAbsolutePath().normalize()))
            throw IllegalStateException("File $file is outside of output directory!")
        return file
    }
    
    private fun addName(name: String): Boolean {
        if (name.startsWith('/') || name.split('/').any { it == ".." })
            throw IllegalStateException("Entry $name is outside of output!")
        return names.add(name)
    }
    
    override fun close() {
        zip?.close()
    }
    
}
