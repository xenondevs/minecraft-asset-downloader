package xyz.xenondevs.downloader.extractor

import io.ktor.client.*
import io.ktor.utils.io.core.*
import org.slf4j.Logger
import xyz.xenondevs.downloader.util.downloadBuffered
import java.nio.file.Path
import java.util.*
import java.util.function.Predicate
import java.util.zip.ZipInputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.inputStream
import kotlin.io.path.outputStream

private const val GITHUB_FORMAT = "https://github.com/InventivetalentDev/minecraft-assets/archive/refs/heads/%s.zip"

class GitHubExtractor(
    private val outputDirectory: Path,
    private val httpClient: HttpClient,
    private val filters: ArrayList<Predicate<String>>,
    private val version: String,
    private val logger: Logger?
) : Extractor {
    
    private val branchFile = outputDirectory.resolve("temp-branch")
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
    }
    
    private fun extractAssets() {
        logger?.info("Extracting Minecraft assets repository...")
        ZipInputStream(branchFile.inputStream()).use { zis ->
            generateSequence(zis::getNextEntry).forEach { entry ->
                val name = entry.name.drop("minecraft-assets-$version/".length)
                val actualName = name.substringAfterLast('/')
                if (name.isEmpty() || actualName.startsWith('_') || actualName == ".mcassetsroot" || !name.startsWith("assets/"))
                    return@forEach
                
                if (!filters.all { it.test(name) })
                    return@forEach
                
                val file = outputDirectory.resolve(name)
                if (!file.toAbsolutePath().normalize().startsWith(outputDirectory.toAbsolutePath().normalize()))
                    throw IllegalStateException("File $file is outside of output directory!")
                
                if (!entry.isDirectory) {
                    file.createParentDirectories()
                    file.outputStream().use(zis::copyTo)
                } else file.createDirectories()
                
                zis.closeEntry()
                
            }
        }
    }
    
}