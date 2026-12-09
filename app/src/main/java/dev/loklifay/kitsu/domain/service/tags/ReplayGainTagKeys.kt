package dev.loklifay.kitsu.domain.service.tags

import dev.loklifay.kitsu.domain.model.ReplayGainValues
import dev.loklifay.kitsu.domain.model.r128GainOf
import java.util.Locale
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagField
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v22Tag
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.jaudiotagger.tag.id3.valuepair.TextEncoding
import org.jaudiotagger.tag.mp4.Mp4Tag
import org.jaudiotagger.tag.mp4.field.Mp4TagReverseDnsField
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.jaudiotagger.tag.wav.WavTag

/**
 * Where a container keeps ReplayGain per the 2.0 spec: TXXX in ID3, `----:com.apple.iTunes:` atoms in MP4, Vorbis
 * comments elsewhere; Opus has only `R128_*_GAIN` (RFC 7845 §5.2.1: Q7.8 dB against −23 LUFS). Names match
 * case-insensitively, so another tool's tag is replaced, not duplicated.
 */
object ReplayGainTagKeys {

    /** Writes [values] over whatever gains the tag held; a null value removes its field. */
    fun Tag.putReplayGain(values: ReplayGainValues, opus: Boolean) {
        if (opus) {
            putFields(
                remove = REPLAY_GAIN_NAMES + R128_NAMES,
                fields = listOfNotNull(
                    values.trackGainDb?.let { R128_TRACK_GAIN to r128(it) },
                    values.albumGainDb?.let { R128_ALBUM_GAIN to r128(it) },
                ),
            )
            return
        }
        val fields = textOf(values).mapNotNull { (name, text) -> text?.let { name to it } }
        putFields(remove = REPLAY_GAIN_NAMES, fields = fields)
    }

    /** The four ReplayGain fields by name, as text the way foobar2000 writes it; null for a field that goes. */
    fun textOf(values: ReplayGainValues): Map<String, String?> = mapOf(
        TRACK_GAIN to values.trackGainDb?.let(::gain),
        TRACK_PEAK to values.trackPeak?.let(::peak),
        ALBUM_GAIN to values.albumGainDb?.let(::gain),
        ALBUM_PEAK to values.albumPeak?.let(::peak),
    )

    private fun Tag.putFields(remove: Set<String>, fields: List<Pair<String, String>>) {
        when (this) {
            is AbstractID3v2Tag -> putTxxx(remove, fields)

            is WavTag -> {
                val id3 = iD3Tag ?: WavTag.createDefaultID3Tag().also(::setID3Tag)
                id3.putTxxx(remove, fields)
            }

            is Mp4Tag -> {
                fieldIds().filter { it.substringAfterLast(':').uppercase() in remove }.forEach(::deleteField)
                fields.forEach { (name, value) ->
                    val atom = name.lowercase()
                    setField(Mp4TagReverseDnsField("$ITUNES_PREFIX$atom", ITUNES_ISSUER, atom, value))
                }
            }

            is FlacTag -> vorbisCommentTag.putComments(remove, fields)

            is VorbisCommentTag -> putComments(remove, fields)

            else -> throw UnsupportedOperationException("No ReplayGain fields in ${this::class.simpleName}")
        }
    }

    /** All TXXX frames share one id, so the ones to keep are taken out with the rest and put back. */
    private fun AbstractID3v2Tag.putTxxx(remove: Set<String>, fields: List<Pair<String, String>>) {
        val id = if (this is ID3v22Tag) TXXX_V22 else TXXX
        val kept = getFields(id).filterNot { field ->
            ((field as? AbstractID3v2Frame)?.body as? FrameBodyTXXX)?.description?.uppercase() in remove
        }
        removeFrame(id)
        kept.forEach(::addField)
        fields.forEach { (name, value) ->
            addField(createFrame(id).apply { body = FrameBodyTXXX(TextEncoding.ISO_8859_1, name, value) })
        }
    }

    private fun VorbisCommentTag.putComments(remove: Set<String>, fields: List<Pair<String, String>>) {
        fieldIds().filter { it.uppercase() in remove }.forEach(::deleteField)
        fields.forEach { (name, value) -> setField(name, value) }
    }

    private fun Tag.fieldIds(): Set<String> = fields.asSequence().map(TagField::getId).toSet()

    private fun gain(db: Float) = String.format(Locale.ROOT, "%.2f dB", db)

    private fun peak(linear: Float) = String.format(Locale.ROOT, "%.6f", linear)

    private fun r128(db: Float): String = r128GainOf(db).toString()

    const val TRACK_PREFIX = "REPLAYGAIN_TRACK_"
    private const val TRACK_GAIN = "${TRACK_PREFIX}GAIN"
    private const val TRACK_PEAK = "${TRACK_PREFIX}PEAK"
    private const val ALBUM_GAIN = "REPLAYGAIN_ALBUM_GAIN"
    private const val ALBUM_PEAK = "REPLAYGAIN_ALBUM_PEAK"
    private const val R128_TRACK_GAIN = "R128_TRACK_GAIN"
    private const val R128_ALBUM_GAIN = "R128_ALBUM_GAIN"
    private val REPLAY_GAIN_NAMES = setOf(TRACK_GAIN, TRACK_PEAK, ALBUM_GAIN, ALBUM_PEAK)
    private val R128_NAMES = setOf(R128_TRACK_GAIN, R128_ALBUM_GAIN)
    private const val TXXX = "TXXX"
    private const val TXXX_V22 = "TXX"
    private const val ITUNES_ISSUER = "com.apple.iTunes"
    private const val ITUNES_PREFIX = "----:$ITUNES_ISSUER:"
}
