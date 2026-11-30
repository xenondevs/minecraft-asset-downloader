package xyz.xenondevs.downloader.extractor

import com.google.gson.JsonObject
import io.ktor.client.*
import kotlinx.coroutines.delay
import org.slf4j.Logger
import xyz.xenondevs.downloader.AssetOutput
import xyz.xenondevs.downloader.util.downloadBuffered
import java.net.ConnectException
import java.util.function.Predicate
import kotlin.time.Duration.Companion.seconds

private const val DOWNLOAD_URL = "https://resources.download.minecraft.net/"

internal class AssetIndexExtractor(
    private val output: AssetOutput,
    private val httpClient: HttpClient,
    private val filters: ArrayList<Predicate<String>>,
    private val index: JsonObject,
    private val logger: Logger?
) : Extractor {
    
    override suspend fun extract() {
        val objects = index.getAsJsonObject("objects")
        val toDownload = objects.keySet().filter { name -> filters.all { it.test("assets/$name") } }.toMutableList()
        val total = toDownload.size
        val logStep = if (total > 100) 20 else 5
        var count = 0
        var failCount = 0
        while (toDownload.isNotEmpty()) {
            if (failCount > 5) throw ConnectException("Failed to download asset index. Check your firewall settings ($DOWNLOAD_URL).")
            
            val name = toDownload[0]
            val hash = objects.get(name).asJsonObject.get("hash").asString
            val url = "$DOWNLOAD_URL${hash.take(2)}/$hash"
            
            try {
                output.write("assets/$name", hash) { file ->
                    httpClient.downloadBuffered(url, file, null, hash, "SHA1")
                    failCount = 0
                    if (++count % logStep == 0 || count == total) logger?.info("Downloaded $count/$total needed assets from asset index.")
                }
            } catch (ex: ConnectException) { // Likely rate-limited, wait a bit and try again
                ++failCount
                delay(30.seconds)
                continue
            }
            toDownload.removeAt(0)
        }
    }
}