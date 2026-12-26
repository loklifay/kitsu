package dev.loklifay.kitsu.domain.model

import com.squareup.moshi.JsonClass

/** [notes] is Markdown. */
@JsonClass(generateAdapter = true)
data class AppRelease(
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String,
)

private val RELEASE_TAG = Regex("""v?(\d{4})\.(\d{1,2})\.(\d{1,2})""")

/** Must match `versionCode` in `app/build.gradle.kts`. */
fun versionCodeOfTag(tag: String): Int? {
    val (year, month, day) = RELEASE_TAG.matchEntire(tag)?.destructured ?: return null
    return year.toInt() * YEAR_FACTOR + month.toInt() * MONTH_FACTOR + day.toInt()
}

private const val YEAR_FACTOR = 10_000
private const val MONTH_FACTOR = 100
