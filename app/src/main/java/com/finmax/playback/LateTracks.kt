package com.finmax.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser
import java.io.EOFException

/** ExoPlayer's own readers, with [ZippedSubtitles] and [LateTracks] for MKV. */
@UnstableApi
class FinmaxExtractors : ExtractorsFactory {
    private val base = DefaultExtractorsFactory()
    private var parsers: SubtitleParser.Factory = DefaultSubtitleParserFactory()
    private var parse = true
    @Suppress("DEPRECATION")
    override fun experimentalSetTextTrackTranscodingEnabled(enabled: Boolean) = apply { parse = enabled; base.experimentalSetTextTrackTranscodingEnabled(enabled) }
    override fun setSubtitleParserFactory(factory: SubtitleParser.Factory) = apply { parsers = factory; base.setSubtitleParserFactory(factory) }
    override fun experimentalSetCodecsToParseWithinGopSampleDependencies(codecs: Int) = apply { base.experimentalSetCodecsToParseWithinGopSampleDependencies(codecs) }
    override fun createExtractors() = wrap(base.createExtractors())
    override fun createExtractors(uri: Uri, headers: Map<String, List<String>>) = wrap(base.createExtractors(uri, headers))
    private fun wrap(all: Array<Extractor>) = Array(all.size) { i ->
        if (all[i] is MatroskaExtractor) LateTracks(ZippedSubtitles(parsers, if (parse) 0 else MatroskaExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA)) else all[i]
    }
}

/**
 * ExoPlayer refuses a whole MKV when one of its tracks is zipped, which older tools do to picture subtitles.
 * Its picture subtitle reader unzips them by itself, so all it takes is to call them unzipped here.
 */
@UnstableApi
internal class ZippedSubtitles(parsers: SubtitleParser.Factory, flags: Int) : MatroskaExtractor(parsers, flags) {
    override fun integerElement(id: Int, value: Long) =
        super.integerElement(id, if (id == COMPRESSION && value == ZLIB) HEADER_STRIPPING else value)

    private companion object {
        const val COMPRESSION = 0x4254
        const val ZLIB = 0L
        const val HEADER_STRIPPING = 3L // with nothing to put back, this leaves the data as it is
    }
}

/**
 * Some tools move an MKV's list of tracks behind the film when it has outgrown its place at the front.
 * ExoPlayer reads front to back and drops everything before that list: a black picture that can't be
 * skipped. Here the list is fetched first and handed to [mkv] ahead of the film. Other files only have
 * their first few kilobytes looked at, which stay buffered.
 */
@UnstableApi
internal class LateTracks(private val mkv: Extractor) : Extractor {
    private var checked = false
    /** Everything up to the film's first element, and where the late list starts. */
    private var head = ByteArray(0)
    private var tracksAt = C.INDEX_UNSET.toLong()

    override fun sniff(input: ExtractorInput) = mkv.sniff(input)
    override fun getSniffFailureDetails() = mkv.sniffFailureDetails
    override fun init(output: androidx.media3.extractor.ExtractorOutput) = mkv.init(output)
    override fun release() = mkv.release()
    override fun getUnderlyingImplementation(): Extractor = mkv.underlyingImplementation
    override fun seek(position: Long, timeUs: Long) = mkv.seek(position, timeUs)

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!checked) {
            checked = true
            if (input.position == 0L) {
                try { look(input) } catch (_: EOFException) { tracksAt = C.INDEX_UNSET.toLong() } finally { input.resetPeekPosition() }
            }
        }
        if (tracksAt == C.INDEX_UNSET.toLong()) return mkv.read(input, seekPosition)
        if (input.position != tracksAt) {
            seekPosition.position = tracksAt
            return Extractor.RESULT_SEEK
        }
        val list = try { late(input) } catch (_: EOFException) { null }
        if (list != null) {
            feed(head, 0, input.length)
            feed(list, tracksAt, input.length)
        }
        seekPosition.position = if (list != null) head.size.toLong() else 0
        tracksAt = C.INDEX_UNSET.toLong()
        return Extractor.RESULT_SEEK
    }

    /** The whole track list [input] is at, or null when something else is there. */
    private fun late(input: ExtractorInput): ByteArray? {
        val list = element(input)
        val size = input.peekPosition + list.size - tracksAt
        input.resetPeekPosition()
        if (list.id != TRACKS || size !in 1..MAX_LIST) return null
        return ByteArray(size.toInt()).also { input.readFully(it, 0, it.size) }
    }

    /** Lets [mkv] read [bytes] as if it had come to [at] in the file. */
    private fun feed(bytes: ByteArray, at: Long, length: Long) {
        val from = java.io.ByteArrayInputStream(bytes)
        val part = DefaultExtractorInput(DataReader { to, offset, count -> from.read(to, offset, count) }, at, length)
        while (mkv.read(part, PositionHolder()) == Extractor.RESULT_CONTINUE) Unit
    }

    private fun look(input: ExtractorInput) {
        val ebml = element(input)
        if (ebml.id != EBML || ebml.size !in 0..MAX_STEP) return
        input.advancePeekPosition(ebml.size.toInt())
        if (element(input).id != SEGMENT) return
        val start = input.peekPosition
        var late = C.INDEX_UNSET.toLong()
        while (true) {
            val e = element(input)
            when {
                e.id == TRACKS -> return
                e.id == CLUSTER -> break
                e.size !in 0..MAX_STEP -> return
                e.id == SEEK_HEAD -> tracksIn(input, input.peekPosition + e.size)?.let { late = start + it }
                else -> input.advancePeekPosition(e.size.toInt())
            }
        }
        if (late <= input.peekPosition) return
        input.resetPeekPosition()
        head = ByteArray(start.toInt()).also { input.peekFully(it, 0, it.size) }
        tracksAt = late
    }

    /** Where the table of contents, which ends at [end], says the track list is. */
    private fun tracksIn(input: ExtractorInput, end: Long): Long? {
        var found: Long? = null
        while (input.peekPosition < end) {
            val entry = element(input)
            val entryEnd = input.peekPosition + entry.size
            if (entry.size !in 0..MAX_STEP) throw EOFException()
            if (entry.id == SEEK) {
                var id = 0L
                var at = 0L
                while (input.peekPosition < entryEnd) {
                    val field = element(input)
                    if (field.size !in 0..8) throw EOFException()
                    val value = number(input, field.size.toInt())
                    if (field.id == SEEK_ID) id = value else if (field.id == SEEK_AT) at = value
                }
                if (id == TRACKS) found = at
            } else input.advancePeekPosition(entry.size.toInt())
        }
        return found
    }

    private class Element(val id: Long, val size: Long)

    private fun element(input: ExtractorInput) = Element(varint(input, true), varint(input, false))

    private fun varint(input: ExtractorInput, marker: Boolean): Long {
        val first = number(input, 1)
        val more = java.lang.Long.numberOfLeadingZeros(first) - 56
        if (more > 7) throw EOFException()
        val top = if (marker) first else first and (0x7FL shr more)
        return (top shl (8 * more)) or number(input, more)
    }

    private fun number(input: ExtractorInput, bytes: Int): Long {
        val b = ByteArray(bytes)
        input.peekFully(b, 0, bytes)
        return b.fold(0L) { n, x -> (n shl 8) or (x.toLong() and 0xFF) }
    }

    private companion object {
        const val EBML = 0x1A45DFA3L
        const val SEGMENT = 0x18538067L
        const val SEEK_HEAD = 0x114D9B74L
        const val SEEK = 0x4DBBL
        const val SEEK_ID = 0x53ABL
        const val SEEK_AT = 0x53ACL
        const val TRACKS = 0x1654AE6BL
        const val CLUSTER = 0x1F43B675L
        const val MAX_STEP = 1L shl 20
        const val MAX_LIST = 16L shl 20
    }
}
