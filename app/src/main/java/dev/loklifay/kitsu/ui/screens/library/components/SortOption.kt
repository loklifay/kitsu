package dev.loklifay.kitsu.ui.screens.library.components

import androidx.annotation.DrawableRes

data class SortOption<T>(val mode: T, val label: String, @param:DrawableRes val icon: Int)

typealias SortDirection = dev.loklifay.kitsu.domain.model.SortDirection
