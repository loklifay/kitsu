package dev.loklifay.kitsu.domain.service

import dev.loklifay.kitsu.util.WallClock
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What a token of the public API may do; [wire] is how requests and the help name it. */
enum class ApiScope(val wire: String) {
    READ("read"),
    LYRICS("lyrics"),
    TAGS("tags"),
    PLAYLISTS("playlists"),
    FILES("files"),
}

/** [secret] is what a client sends; [id] names the token in the app without showing it. */
data class ApiToken(
    val id: String,
    val name: String,
    val secret: String,
    val scopes: Set<ApiScope>,
    val createdAtMs: Long,
)

/**
 * Tokens of the public Wi-Fi API. They live only in memory, until the server stops: nothing that grants access
 * to the library is ever written to disk or carried into a backup.
 */
@Singleton
class WifiApiTokens @Inject constructor(private val clock: WallClock) {

    private val random = SecureRandom()

    private val _tokens = MutableStateFlow<List<ApiToken>>(emptyList())
    val tokens: StateFlow<List<ApiToken>> = _tokens.asStateFlow()

    /** Reading comes with every token: no write can name its tracks without it. */
    fun create(name: String, scopes: Set<ApiScope>): ApiToken {
        val bytes = ByteArray(SECRET_BYTES).also(random::nextBytes)
        val token = ApiToken(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            secret = SECRET_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes),
            scopes = scopes + ApiScope.READ,
            createdAtMs = clock.nowMs(),
        )
        _tokens.update { it + token }
        return token
    }

    fun revoke(id: String) {
        _tokens.update { tokens -> tokens.filterNot { it.id == id } }
    }

    fun clear() {
        _tokens.value = emptyList()
    }

    /** The token an `Authorization` header carries, compared in constant time; null for anything else. */
    fun authorize(authorization: String?): ApiToken? {
        val presented = bearerOf(authorization)?.toByteArray(Charsets.UTF_8) ?: return null
        return _tokens.value.firstOrNull { MessageDigest.isEqual(presented, it.secret.toByteArray(Charsets.UTF_8)) }
    }

    internal companion object {
        /** 256 bits: guessing is out of reach without any throttle. */
        private const val SECRET_BYTES = 32
        private const val SECRET_PREFIX = "kitsu_"
        private const val BEARER = "Bearer "

        fun bearerOf(authorization: String?): String? {
            val header = authorization?.trim() ?: return null
            if (!header.startsWith(BEARER, ignoreCase = true)) return null
            return header.substring(BEARER.length).trim().takeIf { it.isNotEmpty() }
        }
    }
}
