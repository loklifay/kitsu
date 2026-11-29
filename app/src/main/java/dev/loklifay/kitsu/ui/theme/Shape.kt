package dev.loklifay.kitsu.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes

val KitsuShapes = Shapes(
    extraSmall = RoundedCornerShape(KitsuRadius.XS),
    small = RoundedCornerShape(KitsuRadius.S),
    medium = RoundedCornerShape(KitsuRadius.L),
    large = RoundedCornerShape(KitsuRadius.XXL),
    extraLarge = RoundedCornerShape(KitsuRadius.XXXXL),
)
