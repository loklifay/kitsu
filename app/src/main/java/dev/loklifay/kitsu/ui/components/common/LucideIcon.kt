package dev.loklifay.kitsu.ui.components.common

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.res.vectorResource
import com.composables.icons.lucide.R as Lucide

/**
 * Vector drawables, so resource shrinking drops unused glyphs.
 * Drawn at the Material counterpart's size, see [MATERIAL_SIZE].
 */
@Composable
fun lucide(@DrawableRes id: Int): ImageVector = glyph(id, filled = false)

/** Lucide ships outlines only, so a filled state fills the shapes; an open stroke fills along its chord. */
@Composable
fun lucideFilled(@DrawableRes id: Int): ImageVector = glyph(id, filled = true)

@Composable
private fun glyph(@DrawableRes id: Int, filled: Boolean): ImageVector {
    val source = ImageVector.vectorResource(id)
    val scale = (if (filled) FILLED_MATERIAL_SIZE[id] else null) ?: MATERIAL_SIZE[id] ?: 1f
    if (!filled && scale == 1f) return source
    return remember(source, filled, scale) { source.rebuilt(filled, scale) }
}

/**
 * Scales about the centre, keeping the stroke 2 units wide.
 * Filled, a closed shape drops its stroke, which would merge pause's two bars.
 */
internal fun ImageVector.rebuilt(filled: Boolean, scale: Float): ImageVector = ImageVector.Builder(
    name = if (filled) "$name.filled" else name,
    defaultWidth = defaultWidth,
    defaultHeight = defaultHeight,
    viewportWidth = viewportWidth,
    viewportHeight = viewportHeight,
    tintColor = tintColor,
    tintBlendMode = tintBlendMode,
    autoMirror = autoMirror,
).apply {
    addGroup(pivotX = viewportWidth / 2, pivotY = viewportHeight / 2, scaleX = scale, scaleY = scale)
    addCopy(root, filled, scale)
    clearGroup()
}.build()

private fun ImageVector.Builder.addCopy(group: VectorGroup, filled: Boolean, scale: Float) {
    for (node in group) {
        when (node) {
            is VectorPath -> addPath(
                pathData = node.pathData,
                pathFillType = node.pathFillType,
                name = node.name,
                fill = if (filled) SolidColor(Color.Black) else node.fill,
                fillAlpha = node.fillAlpha,
                stroke = if (filled && node.pathData.lastOrNull() is PathNode.Close) null else node.stroke,
                strokeAlpha = node.strokeAlpha,
                strokeLineWidth = node.strokeLineWidth / scale,
                strokeLineCap = node.strokeLineCap,
                strokeLineJoin = node.strokeLineJoin,
                strokeLineMiter = node.strokeLineMiter,
            )

            is VectorGroup -> {
                addGroup(
                    name = node.name,
                    rotate = node.rotation,
                    pivotX = node.pivotX,
                    pivotY = node.pivotY,
                    scaleX = node.scaleX,
                    scaleY = node.scaleY,
                    translationX = node.translationX,
                    translationY = node.translationY,
                    clipPathData = node.clipPathData,
                )
                addCopy(node, filled, scale)
                clearGroup()
            }
        }
    }
}

/**
 * Scale drawing each glyph at its Material counterpart's size: (Material extent − 2) / (Lucide extent − 2).
 * `chevron_down` follows ExpandMore, not ArrowDropDown; `headphones` splits Headphones and BluetoothAudio.
 */
private val MATERIAL_SIZE: Map<Int, Float> = mapOf(
    Lucide.drawable.lucide_ic_skip_back to 0.56f,
    Lucide.drawable.lucide_ic_skip_forward to 0.56f,
    Lucide.drawable.lucide_ic_maximize to 0.67f,
    Lucide.drawable.lucide_ic_pause to 0.67f,
    Lucide.drawable.lucide_ic_play to 0.67f,
    Lucide.drawable.lucide_ic_shuffle to 0.70f,
    Lucide.drawable.lucide_ic_file_down to 0.75f,
    Lucide.drawable.lucide_ic_brackets to 0.78f,
    Lucide.drawable.lucide_ic_refresh_cw to 0.78f,
    Lucide.drawable.lucide_ic_sliders_vertical to 0.78f,
    Lucide.drawable.lucide_ic_user to 0.78f,
    Lucide.drawable.lucide_ic_bug to 0.80f,
    Lucide.drawable.lucide_ic_dices to 0.80f,
    Lucide.drawable.lucide_ic_file_text to 0.80f,
    Lucide.drawable.lucide_ic_list_filter to 0.80f,
    Lucide.drawable.lucide_ic_notebook_text to 0.80f,
    Lucide.drawable.lucide_ic_pencil to 0.80f,
    Lucide.drawable.lucide_ic_trash_2 to 0.80f,
    Lucide.drawable.lucide_ic_chevron_down to 0.83f,
    Lucide.drawable.lucide_ic_chevron_right to 0.83f,
    Lucide.drawable.lucide_ic_chevron_up to 0.83f,
    Lucide.drawable.lucide_ic_download to 0.83f,
    Lucide.drawable.lucide_ic_upload to 0.83f,
    Lucide.drawable.lucide_ic_mic to 0.85f,
    Lucide.drawable.lucide_ic_mic_off to 0.85f,
    Lucide.drawable.lucide_ic_minus to 0.86f,
    Lucide.drawable.lucide_ic_plus to 0.86f,
    Lucide.drawable.lucide_ic_search to 0.86f,
    Lucide.drawable.lucide_ic_settings to 0.86f,
    Lucide.drawable.lucide_ic_bell to 0.88f,
    Lucide.drawable.lucide_ic_ellipsis to 0.88f,
    Lucide.drawable.lucide_ic_ellipsis_vertical to 0.88f,
    Lucide.drawable.lucide_ic_puzzle to 0.88f,
    Lucide.drawable.lucide_ic_arrow_up_down to 0.89f,
    Lucide.drawable.lucide_ic_bookmark to 0.89f,
    Lucide.drawable.lucide_ic_image to 0.89f,
    Lucide.drawable.lucide_ic_image_plus to 0.89f,
    Lucide.drawable.lucide_ic_layout_grid to 0.89f,
    Lucide.drawable.lucide_ic_list_video to 0.89f,
    Lucide.drawable.lucide_ic_music to 0.89f,
    Lucide.drawable.lucide_ic_save to 0.89f,
    Lucide.drawable.lucide_ic_share_2 to 0.89f,
    Lucide.drawable.lucide_ic_sliders_horizontal to 0.89f,
    Lucide.drawable.lucide_ic_square_check to 0.89f,
    Lucide.drawable.lucide_ic_audio_lines to 0.90f,
    Lucide.drawable.lucide_ic_ban to 0.90f,
    Lucide.drawable.lucide_ic_circle_alert to 0.90f,
    Lucide.drawable.lucide_ic_circle_check to 0.90f,
    Lucide.drawable.lucide_ic_circle_play to 0.90f,
    Lucide.drawable.lucide_ic_disc_3 to 0.90f,
    Lucide.drawable.lucide_ic_folder to 0.90f,
    Lucide.drawable.lucide_ic_folder_open to 0.90f,
    Lucide.drawable.lucide_ic_gauge to 0.90f,
    Lucide.drawable.lucide_ic_heart to 0.90f,
    Lucide.drawable.lucide_ic_info to 0.90f,
    Lucide.drawable.lucide_ic_map_pin to 0.90f,
    Lucide.drawable.lucide_ic_palette to 0.90f,
    Lucide.drawable.lucide_ic_pin to 0.90f,
    Lucide.drawable.lucide_ic_repeat to 0.90f,
    Lucide.drawable.lucide_ic_repeat_1 to 0.90f,
    Lucide.drawable.lucide_ic_trash to 0.90f,
    Lucide.drawable.lucide_ic_trending_up to 0.90f,
    Lucide.drawable.lucide_ic_list_x to 0.91f,
    Lucide.drawable.lucide_ic_list_checks to 0.94f,
    Lucide.drawable.lucide_ic_list_music to 0.94f,
    Lucide.drawable.lucide_ic_list_plus to 0.94f,
    Lucide.drawable.lucide_ic_rotate_ccw to 0.94f,
    Lucide.drawable.lucide_ic_headphones to 0.95f,
    Lucide.drawable.lucide_ic_house to 0.95f,
    Lucide.drawable.lucide_ic_lock to 0.95f,
    Lucide.drawable.lucide_ic_lock_open to 0.95f,
    Lucide.drawable.lucide_ic_radio to 0.95f,
    Lucide.drawable.lucide_ic_timer to 0.95f,
    Lucide.drawable.lucide_ic_check_check to 1.06f,
    Lucide.drawable.lucide_ic_history to 1.06f,
    Lucide.drawable.lucide_ic_arrow_down_a_z to 1.07f,
    Lucide.drawable.lucide_ic_cloud_download to 1.10f,
    Lucide.drawable.lucide_ic_phone_call to 1.10f,
    Lucide.drawable.lucide_ic_bookmark_check to 1.11f,
    Lucide.drawable.lucide_ic_refresh_ccw to 1.11f,
    Lucide.drawable.lucide_ic_library to 1.12f,
    Lucide.drawable.lucide_ic_undo_2 to 1.16f,
    Lucide.drawable.lucide_ic_arrow_up_left to 1.30f,
)

private val FILLED_MATERIAL_SIZE: Map<Int, Float> = mapOf(
    Lucide.drawable.lucide_ic_skip_back to 0.63f,
    Lucide.drawable.lucide_ic_skip_forward to 0.63f,
    Lucide.drawable.lucide_ic_pause to 0.78f,
    Lucide.drawable.lucide_ic_play to 0.78f,
    Lucide.drawable.lucide_ic_pin to 0.95f,
)
