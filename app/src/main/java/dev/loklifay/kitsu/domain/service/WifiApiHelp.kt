package dev.loklifay.kitsu.domain.service

/** The groups `GET /api/v1/help?route=` can narrow the help to. */
internal enum class HelpGroup(val wire: String) {
    TRACKS("tracks"),
    LYRICS("lyrics"),
    TAGS("tags"),
    PLAYLISTS("playlists"),
    FILES("files"),
    ;

    companion object {
        fun of(wire: String?): HelpGroup? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * `GET /api/v1/help`: the public API's whole reference, read by an AI agent in one go, one route a line.
 * Routes the token may not call are left out and its missing scopes named. [BASE] becomes the client's address.
 */
internal object WifiApiHelp {

    private const val BASE = "{base}"
    private const val AUTH = """-H "Authorization: Bearer <token>""""

    /** [request] and [answer] are an example: a `curl` call and its answer, shortened. */
    private class HelpRoute(
        val group: HelpGroup,
        val scope: ApiScope,
        val line: String,
        val request: String? = null,
        val answer: String? = null,
    )

    private val ROUTES = listOf(
        HelpRoute(
            HelpGroup.TRACKS,
            ApiScope.READ,
            "GET /tracks?limit=1..500&cursor=&lyrics=missing|plain|synced|any&hidden=1 -> {items,next}; " +
                "pass next as cursor until null; lyrics= adds each row's status and filters by it, a page may come " +
                "back short",
            """curl $AUTH "$BASE/api/v1/tracks?lyrics=missing&limit=2"""",
            """{"items":[{"id":42,"title":"Song","artist":"Band","album":"LP","durationMs":215000,""" +
                """"fileName":"01 Song.flac","lyrics":{"state":"missing"}},...],"next":"NDI6c29uZw"}""",
        ),
        HelpRoute(
            HelpGroup.TRACKS,
            ApiScope.READ,
            "GET /search?q=&limit=1..100 -> {items}; GET /tracks/{id}; GET /tracks/{id}/file -> the audio; " +
                "GET /folders",
            """curl $AUTH "$BASE/api/v1/search?q=band%20song"""",
            """{"items":[{"id":42,"title":"Song",...}]}""",
        ),
        HelpRoute(
            HelpGroup.LYRICS,
            ApiScope.READ,
            """POST /lyrics/status {"ids":[..500]} -> {items:[{id,state,source}]}; state synced|plain|""" +
                "instrumental|missing, not counting text inside file tags. GET /lyrics/{id} -> {state,source,text}, " +
                "tags included",
            """curl $AUTH -d '{"ids":[42,43]}' "$BASE/api/v1/lyrics/status"""",
            """{"items":[{"id":42,"state":"missing"},{"id":43,"state":"synced","source":"lrc"}]}""",
        ),
        HelpRoute(
            HelpGroup.LYRICS,
            ApiScope.LYRICS,
            """POST /lyrics {"lrc":false,"items":[{"id":42,"text":"..."}]} (..200) saves the user's own """ +
                "lyrics: [mm:ss.xx] lines are synced, else plain; text null removes them; lrc true also writes " +
                "synced text to an .lrc beside the file",
            """curl $AUTH -d '{"lrc":true,"items":[{"id":42,"text":"[00:12.30] One\n[00:15.80] Two"}]}' """ +
                """"$BASE/api/v1/lyrics"""",
            """{"items":[{"id":42,"ok":true,"state":"synced","lrc":"01 Song.lrc"}]}""",
        ),
        HelpRoute(HelpGroup.TAGS, ApiScope.READ, "GET /tags/{id} -> the file's tags"),
        HelpRoute(
            HelpGroup.TAGS,
            ApiScope.TAGS,
            """POST /tags {"items":[{"id":42,"fields":{..}}]} (..200); fields """ +
                WifiApiTags.FIELDS.joinToString(",") +
                "; left out keeps, null clears (album, albumArtist, genre, year, extended.NAME)",
            """curl $AUTH -d '{"items":[{"id":42,"fields":{"year":1999,"genre":null}}]}' "$BASE/api/v1/tags"""",
            """{"items":[{"id":42,"ok":true}]}""",
        ),
        HelpRoute(HelpGroup.PLAYLISTS, ApiScope.READ, "GET /playlists -> [{id,name,smart,entries:[{id,trackId}]}]"),
        HelpRoute(
            HelpGroup.PLAYLISTS,
            ApiScope.PLAYLISTS,
            "POST /playlists {name,trackIds} -> {id}; POST /playlists/{id}/add {trackIds}; " +
                "POST /playlists/{id}/remove {entryIds}; POST /favorites {trackIds,value}",
            """curl $AUTH -d '{"name":"Covers","trackIds":[42]}' "$BASE/api/v1/playlists"""",
            """{"id":7}""",
        ),
        HelpRoute(
            HelpGroup.FILES,
            ApiScope.FILES,
            "POST /files/upload?folder={id} multipart; POST /files/move {trackIds,folderId}; " +
                "POST /files/rename {trackId,name}",
            """curl $AUTH -F file=@song.flac "$BASE/api/v1/files/upload?folder=3"""",
            """{"uploaded":1,"failed":[]}""",
        ),
    )

    fun render(scopes: Set<ApiScope>, examples: Boolean, group: HelpGroup?, baseUrl: String): String = buildString {
        appendLine(
            "Kitsu API v1, base /api/v1. ?examples=1 adds curl examples; &route=" +
                HelpGroup.entries.joinToString("|") { it.wire } + " shows one group.",
        )
        appendLine(
            """Header Authorization: Bearer <token>. JSON in and out; errors {"code"}: 401 token, 403 scope. """ +
                "Batches answer each item in order with ok or code; needs_consent: the user must allow the file on " +
                "the phone.",
        )
        val missing = ApiScope.entries.filterNot { it in scopes }
        append("Token scopes: ").append(ApiScope.entries.filter { it in scopes }.joinToString(",") { it.wire })
        if (missing.isNotEmpty()) append("; not granted: ").append(missing.joinToString(",") { it.wire })
        appendLine()
        for (shown in HelpGroup.entries.filter { group == null || it == group }) {
            val routes = ROUTES.filter { it.group == shown && it.scope in scopes }
            if (routes.isEmpty()) continue
            appendLine("[${shown.wire}]")
            for (route in routes) {
                appendLine(route.line)
                if (!examples) continue
                route.request?.let { appendLine(it.replace(BASE, baseUrl)) }
                route.answer?.let(::appendLine)
            }
        }
        append(
            "The phone may stop the server after Android's 6 h a day for background transfers; " +
                "tokens end when it stops.",
        )
    }
}
