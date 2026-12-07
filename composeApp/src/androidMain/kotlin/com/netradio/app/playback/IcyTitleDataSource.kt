package com.netradio.app.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Carries the live "now playing" text from the playback service to the UI layer.
 *
 * Media3 keeps ICY parsing internal (its [androidx.media3.exoplayer.source.IcyDataSource] is
 * package-private) and a MediaController never sees `Player.Listener.onMetadata`, so the
 * service publishes the title here and the controller-side player observes it.
 */
object NowPlayingBus {
    private val _title = MutableStateFlow<String?>(null)
    val title: StateFlow<String?> = _title.asStateFlow()

    fun publish(value: String?) {
        val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
        if (_title.value != normalized) {
            _title.value = normalized
        }
    }
}

/**
 * Strips SHOUTcast/Icecast metadata blocks out of the audio stream and reports the
 * `StreamTitle` they contain.
 *
 * ICY interleaves the body as: `[icy-metaint audio bytes][1 length byte][length * 16 bytes]`.
 * Only the audio part may reach the extractor, otherwise playback turns into noise.
 */
@UnstableApi
class IcyTitleDataSourceFactory(
    private val upstream: DataSource.Factory,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = IcyTitleDataSource(upstream.createDataSource())
}

@UnstableApi
private class IcyTitleDataSource(
    private val upstream: DataSource,
) : DataSource {

    private var metadataInterval = -1
    private var bytesUntilMetadata = -1
    private var scratch = ByteArray(0)

    override fun open(dataSpec: DataSpec): Long {
        val length = upstream.open(dataSpec)
        metadataInterval = parseMetadataInterval(upstream.responseHeaders)
        bytesUntilMetadata = if (metadataInterval > 0) metadataInterval else -1
        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (metadataInterval <= 0) return upstream.read(buffer, offset, length)

        var total = 0
        var targetOffset = offset
        var remaining = length

        while (remaining > 0) {
            if (bytesUntilMetadata > 0) {
                val wanted = minOf(remaining, bytesUntilMetadata)
                val read = upstream.read(buffer, targetOffset, wanted)
                if (read == -1) return if (total > 0) total else -1
                total += read
                targetOffset += read
                remaining -= read
                bytesUntilMetadata -= read
            } else {
                val metadataBytes = readMetadataBlock()
                if (metadataBytes == null) return if (total > 0) total else -1
                bytesUntilMetadata = metadataInterval
            }
        }
        return total
    }

    /** Reads one metadata block; returns null at end of stream. */
    private fun readMetadataBlock(): Unit? {
        val lengthByte = readFully(1) ?: return null
        val blockLength = (lengthByte[0].toInt() and 0xFF) * 16
        if (blockLength == 0) return Unit

        val block = readFully(blockLength) ?: return null
        val text = String(block, Charsets.UTF_8)
        parseStreamTitle(text)?.let(NowPlayingBus::publish)
        return Unit
    }

    private fun readFully(count: Int): ByteArray? {
        if (scratch.size < count) scratch = ByteArray(count)
        var filled = 0
        while (filled < count) {
            val read = upstream.read(scratch, filled, count - filled)
            if (read == -1) return null
            filled += read
        }
        return scratch
    }

    override fun getResponseHeaders(): Map<String, List<String>> =
        // Hide the ICY markers: this data source already removed the metadata blocks, so
        // letting ExoPlayer wrap it again would make it eat real audio bytes.
        upstream.responseHeaders.filterKeys { !it.startsWith("icy-", ignoreCase = true) }

    override fun getUri(): Uri? = upstream.uri

    override fun close() = upstream.close()

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    private companion object {
        fun parseMetadataInterval(headers: Map<String, List<String>>): Int =
            headers.entries
                .firstOrNull { it.key.equals("icy-metaint", ignoreCase = true) }
                ?.value?.firstOrNull()?.trim()?.toIntOrNull()
                ?: -1

        fun parseStreamTitle(metadata: String): String? {
            val marker = "StreamTitle='"
            val start = metadata.indexOf(marker)
            if (start < 0) return null

            val from = start + marker.length
            val end = metadata.indexOf("';", from)
            val raw = if (end > from) metadata.substring(from, end) else metadata.substring(from)

            return raw.trim().trimEnd('\u0000', ';', '\'').trim().takeIf { it.isNotEmpty() }
        }
    }
}
