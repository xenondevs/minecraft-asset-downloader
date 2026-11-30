package xyz.xenondevs.downloader

import com.google.gson.JsonObject
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.serialization.gson.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.Logger
import xyz.xenondevs.downloader.extractor.AssetIndexExtractor
import xyz.xenondevs.downloader.extractor.ClientExtractor
import xyz.xenondevs.downloader.extractor.GitHubExtractor
import java.nio.file.Path
import java.util.function.Predicate
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteIfExists
import kotlin.io.path.deleteRecursively
import kotlin.io.path.moveTo

private const val VERSION_MANIFEST = "https://launchermeta.mojang.com/mc/game/version_manifest.json"

class MinecraftAssetsDownloader(
    private val version: String = "latest",
    private val outputDirectory: Path? = null,
    private val outputFile: Path? = null,
    private val mode: ExtractionMode,
    private val logger: Logger? = null
) {
    
    init {
        require(outputDirectory != null || outputFile != null) { "Either outputDirectory or outputFile must be specified" }
    }
    
    val filters = ArrayList<Predicate<String>>()
    
    private val downloadDirectory: Path =
        outputDirectory ?: outputFile!!.resolveSibling("${outputFile.fileName}.temp")
    
    private lateinit var actualVersion: String
    private lateinit var versionManifest: JsonObject
    
    private suspend fun retrieveVersionManifest(httpClient: HttpClient) {
        if (mode == ExtractionMode.GITHUB && version != "latest" && version != "latest-snapshot") {
            actualVersion = version
            return
        }
        
        logger?.info("Retrieving version manifest...")
        val manifest = httpClient.get(VERSION_MANIFEST).body<JsonObject>()
        actualVersion = when (version) {
            "latest" -> manifest.getAsJsonObject("latest").get("release").asString
            "latest-snapshot" -> manifest.getAsJsonObject("latest").get("snapshot").asString
            else -> version
        }
        if (mode != ExtractionMode.GITHUB) {
            val versions = manifest.getAsJsonArray("versions")
            val versionManifestUrl = versions.first { (it as JsonObject).get("id").asString == actualVersion }.asJsonObject.get("url").asString
            versionManifest = httpClient.get(versionManifestUrl).body<JsonObject>().apply {
                remove("arguments")
                remove("libraries")
                remove("logging")
            }
        }
    }
    
    suspend fun downloadAssets(): Unit = withContext(Dispatchers.IO) {
        val httpClient = HttpClient(CIO) {
            install(ContentNegotiation) { gson() }
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = 10 * 1000
                requestTimeoutMillis = Long.MAX_VALUE
            }
        }
        httpClient.use { downloadAssets(it) }
    }
    
    @OptIn(ExperimentalPathApi::class)
    private suspend fun downloadAssets(httpClient: HttpClient) {
        retrieveVersionManifest(httpClient)
        logger?.info("Downloading minecraft assets for version $actualVersion...")
        val partFile = outputFile?.resolveSibling("${outputFile.fileName}.part")
        try {
            AssetOutput(outputDirectory, downloadDirectory, partFile).use { output ->
                if (mode.allowsGithub) {
                    GitHubExtractor(
                        output,
                        downloadDirectory.resolve("temp-branch"),
                        httpClient,
                        filters,
                        actualVersion,
                        logger
                    ).extract()
                }
                // needs to run before the client extractor, as the client jar contains placeholders for some of these assets
                if (mode.allowsAssetIndex) {
                    AssetIndexExtractor(
                        output,
                        httpClient,
                        filters,
                        httpClient.get(versionManifest.getAsJsonObject("assetIndex").get("url").asString).body(),
                        logger
                    ).extract()
                }
                if (mode.allowsClient) {
                    ClientExtractor(
                        output,
                        downloadDirectory.resolve("temp-client"),
                        httpClient,
                        filters,
                        versionManifest.getAsJsonObject("downloads").getAsJsonObject("client"),
                        logger
                    ).extract()
                }
            }
            if (outputFile != null && partFile != null)
                partFile.moveTo(outputFile, overwrite = true)
            if (outputDirectory == null)
                downloadDirectory.deleteRecursively()
        } finally {
            partFile?.deleteIfExists()
        }
        logger?.info("Finished downloading Minecraft assets!")
    }
    
}