package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Per-output audio settings: each audio output (speaker, wired headphones, Bluetooth device) keeps
 * its own equalizer and playback profile.
 */
@Entity(tableName = "device_profiles", indices = [Index(value = ["deviceAddress"], unique = true)])
data class DeviceProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** Bluetooth MAC address, or "speaker" / "wired" for non-BT outputs */
    val deviceAddress: String,
    /** Device type: "bluetooth", "wired", "speaker" */
    val deviceType: String = "bluetooth",
    /** "graphic" for the platform engine, "parametric" for the app's own DSP */
    @ColumnInfo(defaultValue = "'graphic'")
    val eqMode: String = "graphic",
    /** EQ preset name (e.g., "Flat", "Rock") or "custom" for user-defined bands */
    val eqPreset: String = "Flat",
    /** JSON array of 10 band levels in millibels, e.g. "[0,0,0,0,0,0,0,0,0,0]" */
    val customBandLevels: String = "[0,0,0,0,0,0,0,0,0,0]",
    /** JSON array of [dev.loklifay.kitsu.domain.model.ParametricBand], read when [eqMode] is parametric */
    @ColumnInfo(defaultValue = "'[]'")
    val parametricBands: String = "[]",
    /** Fold both channels together; done by the app's own DSP, so it needs no vendor effect */
    @ColumnInfo(defaultValue = "0")
    val monoOutput: Boolean = false,
    /** -100 hard left to +100 hard right */
    @ColumnInfo(defaultValue = "0")
    val balance: Int = 0,
    /** Per-output attenuation, 0-100 %. 100 is unity: the DSP only turns down, never up */
    @ColumnInfo(defaultValue = "100")
    val outputGain: Int = 100,
    /** A [dev.loklifay.kitsu.domain.model.CrossfeedPreset] key; ignored on the phone speaker */
    @ColumnInfo(defaultValue = "'off'")
    val crossfeed: String = "off",
    /** Playback speed in percent, 50-200. Applied when this output takes over */
    @ColumnInfo(defaultValue = "100")
    val playbackSpeed: Int = 100,
    /** A/V-sync offset in ms, -500 to +500, used when playback resumes on this output */
    @ColumnInfo(defaultValue = "0")
    val bluetoothDelayMs: Int = 0,
    /** Bass boost level 0-1000 */
    val bassBoost: Int = 0,
    /** Virtualizer level 0-1000 */
    val virtualizer: Int = 0,
    /** Limiter/compressor chain, Android 9+ only */
    @ColumnInfo(defaultValue = "0")
    val dynamicsEnabled: Boolean = false,
    /** One of [DynamicsProcessingManager.PRESETS] */
    @ColumnInfo(defaultValue = "'default'")
    val dynamicsPreset: String = "default",
    /** A [dev.loklifay.kitsu.domain.model.OutputMode] key */
    @ColumnInfo(defaultValue = "'processing'")
    val outputMode: String = "processing",
    /** A [dev.loklifay.kitsu.domain.model.ReplayGainMode] key for this output; blank follows the settings */
    @ColumnInfo(defaultValue = "''")
    val replayGainMode: String = "",
    /** False keeps this output from crossfading whatever the settings say */
    @ColumnInfo(defaultValue = "1")
    val allowsCrossfade: Boolean = true,
    /** A [dev.loklifay.kitsu.domain.model.ProcessingOutput] key for this output; blank follows the settings */
    @ColumnInfo(defaultValue = "''")
    val processingOutput: String = "",
    val isActive: Boolean = true,
    val lastConnected: Long = System.currentTimeMillis(),
)
