package dev.loklifay.kitsu.ui.components.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.loklifay.kitsu.R

/** A missing artist is stored as "" and named here, in the interface language. */
@Composable
fun artistLabel(artist: String?): String = artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.unknown_artist)
