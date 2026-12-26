package dev.loklifay.kitsu.data.remote.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Header

/** https://docs.github.com/en/rest/releases/releases#get-the-latest-release (skips drafts and prereleases) */
interface GitHubApi {

    @GET("repos/loklifay/kitsu/releases/latest")
    suspend fun latestRelease(@Header("Accept") accept: String = "application/vnd.github+json"): GitHubRelease
}

@JsonClass(generateAdapter = true)
data class GitHubRelease(
    @param:Json(name = "tag_name") val tagName: String,
    @param:Json(name = "body") val body: String? = null,
    @param:Json(name = "assets") val assets: List<GitHubAsset> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class GitHubAsset(
    @param:Json(name = "name") val name: String,
    @param:Json(name = "size") val size: Long,
    /** `sha256:<hex>`. */
    @param:Json(name = "digest") val digest: String? = null,
    @param:Json(name = "browser_download_url") val downloadUrl: String,
)
