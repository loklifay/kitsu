package dev.loklifay.kitsu.ui.navigation

import java.util.Base64

/**
 * Base64url survives the navigation library's own encoding, which mangles a `content://` URI's slashes and escapes.
 */
fun encodeRouteArg(value: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray())

fun decodeRouteArg(encoded: String): String =
    runCatching { String(Base64.getUrlDecoder().decode(encoded)) }.getOrDefault(encoded)
