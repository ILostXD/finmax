package com.finmax

import android.net.Uri
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import com.finmax.playback.FinmaxExtractors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/** An MKV whose track list was moved behind the film plays and skips like the same file in the usual order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LateTracksTest {
    private val usual = javaClass.getResourceAsStream("/tiny.mkv")!!.readBytes()

    private class Track : TrackOutput {
        var format: Format? = null
        val times = mutableListOf<Long>()
        var bytes = 0
        override fun format(format: Format) { this.format = format }
        override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int =
            input.read(ByteArray(length), 0, length).also { if (it > 0) bytes += it }
        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) { data.skipBytes(length); bytes += length }
        override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) { times += timeUs }
    }

    private class Heard(val tracks: Map<Int, Track>, val seek: SeekMap?, val jumps: List<Long>)

    private fun read(file: ByteArray, skipToUs: Long? = null): Heard {
        val tracks = mutableMapOf<Int, Track>()
        var seek: SeekMap? = null
        val out = object : ExtractorOutput {
            override fun track(id: Int, type: Int) = tracks.getOrPut(id) { Track() }
            override fun endTracks() = Unit
            override fun seekMap(map: SeekMap) { seek = map }
        }
        fun at(p: Long) = ByteArrayInputStream(file, p.toInt(), file.size - p.toInt()).let { s ->
            DefaultExtractorInput(DataReader { b, o, n -> s.read(b, o, n) }, p, file.size.toLong())
        }
        val mkv = FinmaxExtractors().createExtractors(Uri.parse("http://x/film.mkv"), emptyMap()).first { e -> at(0).let { runCatching { e.sniff(it) }.getOrDefault(false) } }
        mkv.init(out)
        var input = at(0)
        val jumps = mutableListOf<Long>()
        val to = PositionHolder()
        var skip = skipToUs
        while (true) {
            if (skip != null && seek != null && tracks.values.any { it.times.isNotEmpty() }) {
                val p = seek!!.getSeekPoints(skip).first
                tracks.values.forEach { it.times.clear() }
                mkv.seek(p.position, p.timeUs)
                input = at(p.position)
                skip = null
            }
            when (mkv.read(input, to)) {
                Extractor.RESULT_SEEK -> { jumps += to.position; input = at(to.position) }
                Extractor.RESULT_END_OF_INPUT -> return Heard(tracks, seek, jumps)
            }
            assertTrue("goes round in circles", jumps.size < 20)
        }
    }

    /** [usual] with its Tracks replaced by empty space and written at the end, as mkvpropedit does. */
    private fun late(extra: ByteArray = ByteArray(0)): ByteArray {
        fun find(vararg id: Int, from: Int = 0) = (from until usual.size - id.size).first { i -> id.indices.all { usual[i + it] == id[it].toByte() } }
        fun ByteArray.put(at: Int, bytes: Int, value: Long) { for (i in 0 until bytes) this[at + i] = (value shr (8 * (bytes - 1 - i))).toByte() }
        val segment = find(0x18, 0x53, 0x80, 0x67)
        val start = segment + 12
        val contents = find(0x11, 0x4D, 0x9B, 0x74)
        val entry = find(0x53, 0xAB, 0x84, 0x16, 0x54, 0xAE, 0x6B)
        val list = find(0x16, 0x54, 0xAE, 0x6B, from = entry + 8)
        val lead = usual[list + 4].toInt() and 0xFF
        val more = Integer.numberOfLeadingZeros(lead) - 24
        var size = lead and (0x7F shr more)
        repeat(more) { size = (size shl 8) or (usual[list + 5 + it].toInt() and 0xFF) }
        val whole = 5 + more + size
        val moved = usual.copyOfRange(list, list + 4) + ByteArray(8) + usual.copyOfRange(list + 5 + more, list + whole) + extra
        moved.put(4, 8, (1L shl 56) or (size + extra.size).toLong())
        val file = usual + moved
        file[list] = 0xEC.toByte() // Void, with an eight-byte size
        file.put(list + 1, 8, (1L shl 56) or (whole - 9).toLong())
        file.put(segment + 4, 8, (1L shl 56) or (file.size - start).toLong())
        // The new position needs two bytes where one was: the empty space behind the table gives one up.
        val at = entry + 10
        assertEquals(0x81.toByte(), usual[at - 1])
        file[entry - 1]++
        file[contents + 4]++
        val space = contents + 5 + (usual[contents + 4].toInt() and 0x7F)
        assertEquals(0xEC.toByte(), usual[space])
        file[space + 8]--
        file[at - 1] = 0x82.toByte()
        val to = (usual.size - start).toLong()
        return file.copyOfRange(0, at) + byteArrayOf((to shr 8).toByte(), to.toByte()) + file.copyOfRange(at + 1, space + 9) + file.copyOfRange(space + 10, file.size)
    }

    @Test fun `a late track list gives the same film`() {
        val a = read(usual)
        val b = read(late())
        assertEquals(2, a.tracks.size)
        assertEquals(a.tracks.keys, b.tracks.keys)
        a.tracks.forEach { (id, t) ->
            assertTrue(t.times.isNotEmpty())
            assertEquals(t.times, b.tracks[id]!!.times)
            assertEquals(t.bytes, b.tracks[id]!!.bytes)
            assertEquals(t.format!!.sampleMimeType, b.tracks[id]!!.format!!.sampleMimeType)
        }
        assertEquals(a.seek!!.durationUs, b.seek!!.durationUs)
    }

    @Test fun `it can skip`() {
        for (file in listOf(usual, late())) {
            val h = read(file, skipToUs = 5_000_000)
            assertTrue(h.seek!!.isSeekable)
            assertTrue(h.tracks.values.first { it.format?.width == 160 }.times.first() in 4_000_000..5_000_000)
        }
    }

    @Test fun `a zipped picture subtitle doesn't stop the film`() {
        val pgs = byteArrayOf(0xAE.toByte(), 0xAF.toByte(), 0xD7.toByte(), 0x81.toByte(), 3, 0x73, 0xC5.toByte(), 0x81.toByte(), 3, 0x83.toByte(), 0x81.toByte(), 0x11, 0x86.toByte(), 0x8A.toByte()) +
            "S_HDMV/PGS".toByteArray() +
            byteArrayOf(0x6D, 0x80.toByte(), 0x96.toByte(), 0x62, 0x40, 0x93.toByte(), 0x50, 0x31, 0x81.toByte(), 0, 0x50, 0x32, 0x81.toByte(), 1, 0x50, 0x33, 0x81.toByte(), 0, 0x50, 0x34, 0x84.toByte(), 0x42, 0x54, 0x81.toByte(), 0)
        val h = read(late(pgs))
        assertEquals(3, h.tracks.size)
        assertEquals(read(usual).tracks[1]!!.times, h.tracks[1]!!.times)
    }

    @Test fun `a usual file is read without a detour`() = assertTrue(read(usual).jumps.none { it == 0L })

    @Test fun `a broken table of contents changes nothing`() {
        val cut = late().copyOf(usual.size - 10) // the list it points to is gone
        assertTrue(read(cut).tracks.values.all { it.times.isEmpty() })
    }
}
