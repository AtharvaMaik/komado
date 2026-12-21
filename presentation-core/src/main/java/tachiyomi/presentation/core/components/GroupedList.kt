package tachiyomi.presentation.core.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Where a row sits in an inset group, which decides its rounded corners and whether a separator is drawn above it.
 */
enum class GroupPosition(internal val shape: Shape, internal val separatorAbove: Boolean) {
    Single(RoundedCornerShape(GroupCornerRadius), false),
    First(RoundedCornerShape(topStart = GroupCornerRadius, topEnd = GroupCornerRadius), false),
    Middle(RoundedCornerShape(0.dp), true),
    Last(RoundedCornerShape(bottomStart = GroupCornerRadius, bottomEnd = GroupCornerRadius), true),
    ;

    companion object {
        fun of(index: Int, count: Int): GroupPosition = when {
            count <= 1 -> Single
            index == 0 -> First
            index == count - 1 -> Last
            else -> Middle
        }
    }
}

/**
 * Draws a row as part of a rounded card on the grouped background, with an inset hairline between rows.
 */
@Composable
fun Modifier.groupedItem(position: GroupPosition): Modifier {
    val containerColor = MaterialTheme.colorScheme.surfaceContainer
    val separatorColor = MaterialTheme.colorScheme.outlineVariant
    val withCard = this
        .padding(horizontal = GroupHorizontalInset)
        .clip(position.shape)
        .background(containerColor)
    if (!position.separatorAbove) return withCard
    return withCard.drawWithContent {
        drawContent()
        val strokeWidth = SeparatorThickness.toPx()
        val y = strokeWidth / 2
        drawLine(
            color = separatorColor,
            start = Offset(SeparatorStartInset.toPx(), y),
            end = Offset(size.width, y),
            strokeWidth = strokeWidth,
        )
    }
}

val GroupHorizontalInset = 16.dp
private val GroupCornerRadius = 16.dp
private val SeparatorStartInset = 16.dp
private val SeparatorThickness = 0.5.dp
