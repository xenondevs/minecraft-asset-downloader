package xyz.xenondevs.downloader.extractor

import io.ktor.client.*
import org.apache.commons.compress.archivers.zip.ZipFile
import org.slf4j.Logger
import xyz.xenondevs.downloader.AssetOutput
import xyz.xenondevs.downloader.util.downloadBuffered
import java.nio.file.Path
import java.util.*
import java.util.function.Predicate
import kotlin.io.path.deleteIfExists

private const val GITHUB_FORMAT = "https://github.com/InventivetalentDev/minecraft-assets/archive/refs/heads/%s.zip"

internal class GitHubExtractor(
    private val output: AssetOutput,
    private val branchFile: Path,
    private val httpClient: HttpClient,
    private val filters: ArrayList<Predicate<String>>,
    private val version: String,
    private val logger: Logger?
) : Extractor {
    
    private val downloadUrl = GITHUB_FORMAT.format(version)
    
    override suspend fun extract() {
        
        var lastPrint = 0.0
        httpClient.downloadBuffered(downloadUrl, branchFile,
            progressHandler = if (logger != null) ({ total, current -> // GitHub doesn't provide a content length. So we print every 10 mb
                if (total <= 0) {
                    val currentMb = current.toDouble() / 1_000_000
                    if (currentMb - lastPrint >= 10) {
                        logger.info("Downloading Minecraft assets repository: ${"%.2f".format(Locale.US, currentMb)} MB")
                        lastPrint = currentMb
                    }
                } else {
                    val currentPercentage = current.toDouble() / total.toDouble()
                    if (currentPercentage - lastPrint >= .01) {
                        logger.info(
                            "Downloading Minecraft assets repository: ${"%.0f".format(Locale.US, currentPercentage * 100)}% (" +
                                "${"%.2f".format(Locale.US, current / 1_000_000.0)} MB / " +
                                "${"%.2f".format(Locale.US, total / 1_000_000.0)} MB" +
                                ")"
                        )
                        lastPrint = currentPercentage
                    }
                }
            }) else null)
        extractAssets()
        branchFile.deleteIfExists()
    }
    
    private fun extractAssets() {
        logger?.info("Extracting Minecraft assets repository...")
        val root = "minecraft-assets-$version/"
        ZipFile.builder().setPath(branchFile).get().use { zip ->
            for (entry in zip.entries) {
                if (entry.isDirectory || !entry.name.startsWith(root))
                    continue
                
                val name = entry.name.substring(root.length)
                val actualName = name.substringAfterLast('/')
                if (actualName.startsWith('_') || actualName == ".mcassetsroot" || !name.startsWith("assets/"))
                    continue
                
                if (!filters.all { it.test(name) })
                    continue
                
                output.write(name, zip, entry)
            }
        }
    }
    
}
