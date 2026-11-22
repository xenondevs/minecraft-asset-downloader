package xyz.xenondevs.downloader.extractor

import com.google.gson.JsonObject
import io.ktor.client.*
import org.apache.commons.compress.archivers.zip.ZipFile
import org.slf4j.Logger
import xyz.xenondevs.downloader.AssetOutput
import xyz.xenondevs.downloader.util.IOUtils
import xyz.xenondevs.downloader.util.downloadBuffered
import java.nio.file.Path
import java.util.*
import java.util.function.Predicate
import kotlin.io.path.exists

internal class ClientExtractor(
    private val output: AssetOutput,
    private val clientFile: Path,
    private val httpClient: HttpClient,
    private val filters: ArrayList<Predicate<String>>,
    clientManifest: JsonObject,
    private val logger: Logger?
) : Extractor {
    
    private val size = clientManifest.get("size").asLong
    private val hash = clientManifest.get("sha1").asString
    private val downloadUrl = clientManifest.get("url").asString
    
    override suspend fun extract() {
        download()
        extractAssets()
    }
    
    private suspend fun download() {
        if (clientFile.exists()) {
            if (IOUtils.getFileHash(clientFile, "SHA1") == hash)
                return
        }
        
        var lastPrint = 0.0
        httpClient.downloadBuffered(downloadUrl, clientFile, hash = hash, algorithm = "SHA1",
            progressHandler = if (logger != null) ({ total, current ->
                val percentage = (current.toDouble() / total.toDouble()) * 100
                if (percentage - lastPrint >= 5 || percentage == 100.0) {
                    logger.info("Downloading client: ${"%.2f".format(Locale.US, percentage)}%")
                    lastPrint = percentage
                }
            }) else null
        )
    }
    
    private fun extractAssets() {
        logger?.info("Extracting client assets...")
        ZipFile.builder().setPath(clientFile).get().use { zip ->
            for (entry in zip.entries) {
                if (entry.isDirectory || !entry.name.startsWith("assets/"))
                    continue
                
                if (!filters.all { it.test(entry.name) })
                    continue
                
                output.write(entry.name, zip, entry)
            }
        }
    }
    
}
