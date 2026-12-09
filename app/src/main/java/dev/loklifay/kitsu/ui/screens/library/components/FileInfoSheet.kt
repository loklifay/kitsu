package dev.loklifay.kitsu.ui.screens.library.components

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.lucide.R as Lucide
import dev.loklifay.kitsu.R
import dev.loklifay.kitsu.data.scanner.cue.CueEncoding
import dev.loklifay.kitsu.domain.model.ExtendedTag
import dev.loklifay.kitsu.domain.model.ExtendedTags
import dev.loklifay.kitsu.domain.model.LoudnessSource
import dev.loklifay.kitsu.domain.model.MusicBrainzIds
import dev.loklifay.kitsu.domain.model.ReplayGainSource
import dev.loklifay.kitsu.domain.model.Track
import dev.loklifay.kitsu.domain.model.TrackCue
import dev.loklifay.kitsu.domain.model.TrackGainInfo
import dev.loklifay.kitsu.domain.service.tags.AudioTags
import dev.loklifay.kitsu.ui.components.common.ActionGroup
import dev.loklifay.kitsu.ui.components.common.ActionRow
import dev.loklifay.kitsu.ui.components.common.ActionSheetHeader
import dev.loklifay.kitsu.ui.components.common.FactPill
import dev.loklifay.kitsu.ui.components.common.GroupLabel
import dev.loklifay.kitsu.ui.components.common.KitsuBottomSheet
import dev.loklifay.kitsu.ui.components.common.ToastType
import dev.loklifay.kitsu.ui.components.common.artistLabel
import dev.loklifay.kitsu.ui.components.common.listeningTimeLabel
import dev.loklifay.kitsu.ui.components.common.lucide
import dev.loklifay.kitsu.ui.components.common.rememberFileFacts
import dev.loklifay.kitsu.ui.components.common.showToast
import dev.loklifay.kitsu.ui.screens.loudness.LocalLoudnessTagWriting
import dev.loklifay.kitsu.ui.screens.tageditor.icon
import dev.loklifay.kitsu.ui.screens.tageditor.labelRes
import dev.loklifay.kitsu.ui.theme.KitsuRadius
import dev.loklifay.kitsu.ui.viewmodels.CueSheetInfoViewModel
import dev.loklifay.kitsu.ui.viewmodels.LoudnessViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackStatsViewModel
import dev.loklifay.kitsu.ui.viewmodels.TrackTagsViewModel
import dev.loklifay.kitsu.util.audioFormatName
import dev.loklifay.kitsu.util.formatDuration
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlinx.coroutines.flow.flowOf

/**
 * What the library knows about one file, read-only: every value copies with a tap. Editing lives in
 * the tag editor, which the sheet opens when the screen offers [TrackAction.EditTags].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileInfoSheet(
    track: Track,
    handler: TrackActionHandler,
    onDismiss: () -> Unit,
    statsViewModel: TrackStatsViewModel = hiltViewModel(),
    loudnessViewModel: LoudnessViewModel = hiltViewModel(),
    cueSheetViewModel: CueSheetInfoViewModel = hiltViewModel(),
    tagsViewModel: TrackTagsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val fileFacts = rememberFileFacts()
    // The list this track came from does not read `track_stats`; the count is fetched for the sheet.
    val playCount by remember(track.id) { statsViewModel.playCount(track.id) }
        .collectAsStateWithLifecycle(track.stats?.playCount ?: 0)
    val listeningMs by remember(track.id) { statsViewModel.listeningTime(track.id) }
        .collectAsStateWithLifecycle(0L)
    val lastPlayedAt by remember(track.id) { statsViewModel.lastPlayedAt(track.id) }
        .collectAsStateWithLifecycle(null)
    val gain by remember(track.id) { if (track.id > 0) loudnessViewModel.gain(track.id) else flowOf(null) }
        .collectAsStateWithLifecycle(null)
    val measuring by remember(track.id) { loudnessViewModel.isMeasuring(track.id) }
        .collectAsStateWithLifecycle(false)
    val loudnessSource by loudnessViewModel.source.collectAsStateWithLifecycle()
    val tagWriting = LocalLoudnessTagWriting.current
    val tagsWritable = track.cue != null || AudioTags.isWritable(track.fileName.substringAfterLast('.', ""))
    // A sheet inside the image is a Vorbis comment, always UTF-8; only a `.cue` file has an encoding to tell.
    val sheetFile = track.cue?.sheetPath?.takeIf { it != track.filePath }
    val sheetEncoding by remember(sheetFile) { sheetFile?.let(cueSheetViewModel::encodingOf) ?: flowOf(null) }
        .collectAsStateWithLifecycle(null)

    // The player's track is rebuilt from the session and carries neither, so both come from the library.
    val extended by remember(track.id) {
        if (track.id > 0) tagsViewModel.extendedTags(track.id) else flowOf(track.extended)
    }.collectAsStateWithLifecycle(track.extended)
    val musicBrainz by remember(track.id) {
        if (track.id > 0) tagsViewModel.musicBrainz(track.id) else flowOf(MusicBrainzIds())
    }.collectAsStateWithLifecycle(MusicBrainzIds())

    val copy: (String) -> Unit = { text ->
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(text, text))
        context.showToast(R.string.file_info_copied, ToastType.SUCCESS)
    }

    val tags = listOfNotNull(
        track.album?.let { InfoItem(Lucide.drawable.lucide_ic_disc_3, stringResource(R.string.tag_editor_album), it) },
        track.albumArtist?.let {
            InfoItem(Lucide.drawable.lucide_ic_user_round, stringResource(R.string.tag_editor_album_artist), it)
        },
        track.genre?.let { InfoItem(Lucide.drawable.lucide_ic_shapes, stringResource(R.string.tag_editor_genre), it) },
        track.year?.let {
            InfoItem(Lucide.drawable.lucide_ic_calendar, stringResource(R.string.tag_editor_year), it.toString())
        },
        track.trackNumber?.let {
            InfoItem(Lucide.drawable.lucide_ic_hash, stringResource(R.string.tag_editor_track_num), it.toString())
        },
        track.discNumber?.let {
            InfoItem(Lucide.drawable.lucide_ic_disc, stringResource(R.string.tag_editor_disc_num), it.toString())
        },
    ).filter { it.value.isNotBlank() } + extendedItems(extended)
    val musicBrainzRows = musicBrainzItems(musicBrainz)

    KitsuBottomSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ActionSheetHeader(title = track.title, subtitle = artistLabel(track.artist)) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(KitsuRadius.M))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (track.artworkUri != null) {
                        AsyncImage(
                            model = track.artworkUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = lucide(Lucide.drawable.lucide_ic_music),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            FlowRow(
                modifier = Modifier.padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                audioFormatName(track.fileName, track.mimeType)?.let { FactPill(it) }
                track.bitrate?.let { FactPill(fileFacts.bitrate(it)) }
                track.sampleRate?.let { FactPill(fileFacts.sampleRate(it)) }
                track.bitsPerSample?.let { FactPill(stringResource(R.string.file_info_bits, it)) }
                FactPill(track.duration.formatDuration())
                FactPill(fileFacts.fileSize(track.fileSize))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(
                    label = stringResource(R.string.file_info_play_count),
                    value = playCount.toString(),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stringResource(R.string.file_info_listening_time),
                    value = listeningTimeLabel(listeningMs),
                    modifier = Modifier.weight(1f),
                )
                StatTile(
                    label = stringResource(R.string.file_info_last_played),
                    value = lastPlayedAt?.let {
                        DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
                            .toString()
                    } ?: stringResource(R.string.file_info_never_played),
                    modifier = Modifier.weight(1f),
                )
            }

            if (tags.isNotEmpty()) {
                GroupLabel(stringResource(R.string.file_info_section_metadata))
                ActionGroup {
                    tags.forEach { InfoRow(it, onCopy = copy) }
                }
            }

            if (musicBrainzRows.isNotEmpty()) {
                GroupLabel(stringResource(R.string.file_info_section_musicbrainz))
                ActionGroup {
                    musicBrainzRows.forEach { InfoRow(it, onCopy = copy) }
                }
            }

            if (track.id > 0) {
                GainGroup(
                    gain = gain,
                    measurable = gain?.source != ReplayGainSource.TAGS || loudnessSource == LoudnessSource.MEASUREMENT,
                    measuring = measuring,
                    onMeasure = { loudnessViewModel.remeasure(track.id) },
                    onWriteTags = tagWriting?.takeIf { tagsWritable }?.let { { it.write(listOf(track.id)) } },
                    onCopy = copy,
                )
            }

            GroupLabel(stringResource(R.string.file_info_section_file))
            ActionGroup {
                val fileName = stringResource(R.string.file_info_filename)
                InfoRow(InfoItem(Lucide.drawable.lucide_ic_file_music, fileName, track.fileName), onCopy = copy)
                InfoRow(
                    InfoItem(Lucide.drawable.lucide_ic_folder, stringResource(R.string.file_info_path), track.filePath),
                    onCopy = copy,
                )
                track.cue?.let { cue ->
                    cueItems(cue, track.filePath, sheetEncoding).forEach { InfoRow(it, onCopy = copy) }
                }
                if (AudioTags.isHiddenFromPlatform(track.fileName.substringAfterLast('.', ""))) {
                    val tagsLabel = stringResource(R.string.file_info_tags_location)
                    val tagsValue = stringResource(R.string.file_info_tags_hidden_from_platform)
                    InfoRow(InfoItem(Lucide.drawable.lucide_ic_tag, tagsLabel, tagsValue), onCopy = copy)
                }
                if (track.dateAdded > 0) {
                    // The system's own date and time format, which the user may have changed.
                    val added = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(Date(track.dateAdded))
                    val addedLabel = stringResource(R.string.file_info_date_added)
                    InfoRow(InfoItem(Lucide.drawable.lucide_ic_calendar_plus, addedLabel, added), onCopy = copy)
                }
            }

            FileActions(track, handler, onDismiss)
        }
    }
}

@Composable
private fun FileActions(track: Track, handler: TrackActionHandler, onDismiss: () -> Unit) {
    val actions = listOfNotNull(
        TrackAction.EditTags.takeIf { handler.offers(track, it) },
        TrackAction.GoToFolder.takeIf { it in handler.supported && track.folderId != null },
        TrackAction.Share.takeIf { handler.offers(track, it) && track.id > 0 },
    )
    if (actions.isEmpty()) return
    ActionGroup {
        actions.forEach { action ->
            val (icon, label) = when (action) {
                TrackAction.EditTags -> Lucide.drawable.lucide_ic_pencil to R.string.action_edit_tags
                TrackAction.GoToFolder -> Lucide.drawable.lucide_ic_folder_open to R.string.file_info_show_in_folder
                else -> Lucide.drawable.lucide_ic_share_2 to R.string.action_share
            }
            ActionRow(
                icon = lucide(icon),
                label = stringResource(label),
                onClick = {
                    onDismiss()
                    handler(track, action)
                },
            )
        }
    }
}

/**
 * Where the track's levelling comes from and by how much; a measurable file can be measured here, and a measured
 * one written into its tags.
 */
@Composable
private fun GainGroup(
    gain: TrackGainInfo?,
    measurable: Boolean,
    measuring: Boolean,
    onMeasure: () -> Unit,
    onWriteTags: (() -> Unit)?,
    onCopy: (String) -> Unit,
) {
    val items = gain?.let { gainItems(it) }.orEmpty()
    if (items.isEmpty() && !measurable) return
    GroupLabel(stringResource(R.string.file_info_section_loudness))
    ActionGroup {
        items.forEach { InfoRow(it, onCopy = onCopy) }
        if (measurable) {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_gauge),
                label = stringResource(
                    when {
                        measuring -> R.string.file_info_measuring
                        gain == null -> R.string.file_info_measure
                        else -> R.string.file_info_remeasure
                    },
                ),
                onClick = onMeasure,
                enabled = !measuring,
                trailing = if (measuring) {
                    { CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp) }
                } else {
                    null
                },
            )
        }
        val writable = gain?.source == ReplayGainSource.MEASURED && !gain.measurementInTags
        if (onWriteTags != null && writable && !measuring) {
            ActionRow(
                icon = lucide(Lucide.drawable.lucide_ic_tag),
                label = stringResource(R.string.file_info_write_tags),
                onClick = onWriteTags,
            )
        }
    }
}

@Composable
private fun gainItems(gain: TrackGainInfo): List<InfoItem> {
    val format = rememberGainFormat()
    // Kitsu's peaks are true peaks; another tagger's may be either, so those stay plain numbers.
    val truePeak = gain.source == ReplayGainSource.MEASURED || gain.measurementInTags
    return listOfNotNull(
        gain.trackLufs?.let {
            InfoItem(Lucide.drawable.lucide_ic_gauge, stringResource(R.string.file_info_loudness), format.lufs(it))
        },
        gain.values.trackGainDb?.let {
            InfoItem(
                Lucide.drawable.lucide_ic_volume_2,
                stringResource(R.string.file_info_track_gain),
                format.gain(it, gain.values.trackPeak, truePeak),
            )
        },
        gain.values.albumGainDb?.let {
            InfoItem(
                Lucide.drawable.lucide_ic_disc_3,
                stringResource(R.string.file_info_album_gain),
                format.gain(it, gain.values.albumPeak, truePeak),
            )
        },
        InfoItem(
            when (gain.source) {
                ReplayGainSource.TAGS -> Lucide.drawable.lucide_ic_tag
                ReplayGainSource.MEASURED -> Lucide.drawable.lucide_ic_scan_line
            },
            stringResource(R.string.file_info_gain_source),
            stringResource(
                when {
                    gain.measurementInTags -> R.string.file_info_gain_source_written
                    gain.source == ReplayGainSource.TAGS -> R.string.file_info_gain_source_tags
                    else -> R.string.file_info_gain_source_measured
                },
            ),
        ),
    )
}

private class GainFormat(
    private val lufsUnit: String,
    private val dbUnit: String,
    private val peakLabel: String,
    private val truePeakLabel: String,
    private val truePeakUnit: String,
) {
    fun lufs(value: Double): String = "${String.format(Locale.getDefault(), "%.1f", value)} $lufsUnit"

    fun gain(db: Float, peak: Float?, truePeak: Boolean): String {
        val gain = "${String.format(Locale.getDefault(), "%+.2f", db)} $dbUnit"
        val shown = peak?.takeIf { it > 0f } ?: return gain
        return if (truePeak) {
            val dbtp = DB_PER_AMPLITUDE_DECADE * log10(shown)
            "$gain · $truePeakLabel ${String.format(Locale.getDefault(), "%+.1f", dbtp)} $truePeakUnit"
        } else {
            "$gain · $peakLabel ${String.format(Locale.getDefault(), "%.3f", shown)}"
        }
    }

    private companion object {
        const val DB_PER_AMPLITUDE_DECADE = 20f
    }
}

@Composable
private fun rememberGainFormat(): GainFormat {
    val lufs = stringResource(R.string.unit_lufs)
    val db = stringResource(R.string.unit_db)
    val peak = stringResource(R.string.file_info_peak)
    val truePeak = stringResource(R.string.file_info_true_peak)
    val dbtp = stringResource(R.string.unit_dbtp)
    return remember(lufs, db, peak, truePeak, dbtp) { GainFormat(lufs, db, peak, truePeak, dbtp) }
}

private class InfoItem(@param:DrawableRes val icon: Int, val label: String, val value: String)

/** The extended tags the file holds, a movement as its work's track list names it, with its place. */
@Composable
private fun extendedItems(tags: ExtendedTags): List<InfoItem> {
    val movementPosition = tags.movementNumber?.let { number ->
        tags.movementCount?.let { count -> stringResource(R.string.file_info_movement_position, number, count) }
    }
    return ExtendedTag.entries.mapNotNull { tag ->
        val value = when (tag) {
            ExtendedTag.MOVEMENT -> listOfNotNull(tags.movementLabel, movementPosition).joinToString(" · ")

            // Shown inside the movement's row.
            ExtendedTag.MOVEMENT_NUMBER, ExtendedTag.MOVEMENT_COUNT -> null

            else -> tags[tag]
        }
        value?.takeIf { it.isNotBlank() }?.let { InfoItem(tag.icon, stringResource(tag.labelRes), it) }
    }
}

@Composable
private fun musicBrainzItems(ids: MusicBrainzIds): List<InfoItem> {
    val icon = Lucide.drawable.lucide_ic_fingerprint_pattern
    return listOfNotNull(
        ids.recordingId?.let { InfoItem(icon, stringResource(R.string.file_info_mb_recording), it) },
        ids.releaseTrackId?.let { InfoItem(icon, stringResource(R.string.file_info_mb_release_track), it) },
        ids.releaseId?.let { InfoItem(icon, stringResource(R.string.file_info_mb_release), it) },
        ids.releaseGroupId?.let { InfoItem(icon, stringResource(R.string.file_info_mb_release_group), it) },
        ids.artistIds.ifEmpty { null }?.let {
            InfoItem(icon, stringResource(R.string.file_info_mb_artist), it.joinToString("\n"))
        },
        ids.albumArtistIds.ifEmpty { null }?.let {
            InfoItem(icon, stringResource(R.string.file_info_mb_album_artist), it.joinToString("\n"))
        },
        ids.workIds.ifEmpty { null }?.let {
            InfoItem(icon, stringResource(R.string.file_info_mb_work), it.joinToString("\n"))
        },
    )
}

@Composable
private fun InfoRow(item: InfoItem, onCopy: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.action_copy)) { onCopy(item.value) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = lucide(item.icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = item.value,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Icon(
            imageVector = lucide(Lucide.drawable.lucide_ic_copy),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    ActionGroup(modifier = modifier) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Where a cue track sits in its image and which sheet cut it there. */
@Composable
private fun cueItems(cue: TrackCue, imagePath: String, encoding: CueEncoding?): List<InfoItem> {
    val span = stringResource(
        R.string.file_info_cue_span,
        cue.number,
        (cue.startUs / MICROS_PER_MILLI).formatDuration(),
        cue.endUs?.let { (it / MICROS_PER_MILLI).formatDuration() } ?: stringResource(R.string.file_info_cue_to_end),
    )
    val sheet = if (cue.sheetPath == imagePath) stringResource(R.string.file_info_cue_embedded) else cue.sheetPath
    return listOfNotNull(
        InfoItem(Lucide.drawable.lucide_ic_list_music, stringResource(R.string.file_info_cue_track), span),
        InfoItem(Lucide.drawable.lucide_ic_file_text, stringResource(R.string.file_info_cue_sheet), sheet),
        encoding?.let {
            val name = if (it.byteOrderMark) {
                stringResource(R.string.file_info_cue_encoding_bom, it.charset)
            } else {
                it.charset
            }
            InfoItem(Lucide.drawable.lucide_ic_languages, stringResource(R.string.file_info_cue_encoding), name)
        },
    )
}

private const val MICROS_PER_MILLI = 1_000L
