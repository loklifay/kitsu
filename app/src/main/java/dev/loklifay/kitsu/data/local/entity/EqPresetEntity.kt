package dev.loklifay.kitsu.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A named curve. Both the graphic and the parametric curve are stored, so a preset sounds the same in either mode.
 */
@Entity(tableName = "eq_presets", indices = [Index(value = ["name"], unique = true)])
data class EqPresetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** JSON array of ten band levels in millibels, as `device_profiles.customBandLevels` holds them */
    @ColumnInfo(name = "band_levels") val bandLevels: String,
    /** JSON array of [dev.loklifay.kitsu.domain.model.ParametricBand] */
    @ColumnInfo(name = "parametric_bands") val parametricBands: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis(),
    /** [SOURCE_USER] for a curve saved by hand, [SOURCE_AUTOEQ] for an imported headphone correction */
    @ColumnInfo(defaultValue = "'user'") val source: String = SOURCE_USER,
) {
    companion object {
        const val SOURCE_USER = "user"
        const val SOURCE_AUTOEQ = "autoeq"
    }
}
