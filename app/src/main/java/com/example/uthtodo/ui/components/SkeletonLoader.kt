package com.example.uthtodo.ui.components

import android.content.res.Configuration
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.uthtodo.ui.theme.Dimens
import com.example.uthtodo.ui.theme.UTHTodoTheme

/**
 * Reusable modifier that applies a native skeleton shimmer effect without external libraries.
 */
fun Modifier.skeleton(
    shape: Shape = RoundedCornerShape(Dimens.CornerRadiusSmall),
    isLoading: Boolean = true
): Modifier = if (isLoading) {
    composed {
        val transition = rememberInfiniteTransition(label = "skeleton_shimmer")
        val translateAnim by transition.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1300, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_anim"
        )

        val baseColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        val highlightColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)

        this
            .clip(shape)
            .drawBehind {
                val width = size.width
                val brush = Brush.linearGradient(
                    colors = listOf(baseColor, highlightColor, baseColor),
                    start = Offset(translateAnim * width, 0f),
                    end = Offset((translateAnim + 1f) * width, size.height)
                )
                drawRect(brush = brush)
            }
    }
} else {
    this
}

/**
 * Skeleton placeholder for a single task card (Home & TaskList).
 */
@Composable
fun TaskCardSkeleton(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.CornerRadiusMedium),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.PaddingMedium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Checkbox placeholder
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .skeleton(shape = CircleShape)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                // Title line placeholder
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.65f)
                        .height(16.dp)
                        .skeleton(shape = RoundedCornerShape(4.dp))
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Category chip placeholder
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(18.dp)
                            .skeleton(shape = RoundedCornerShape(6.dp))
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    // Time text placeholder
                    Box(
                        modifier = Modifier
                            .width(80.dp)
                            .height(14.dp)
                            .skeleton(shape = RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}

/**
 * Skeleton placeholder for the Today Progress Card on Home screen.
 */
@Composable
fun TodayProgressCardSkeleton(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(130.dp)
            .skeleton(shape = RoundedCornerShape(Dimens.CornerRadiusLarge))
    )
}

/**
 * Skeleton placeholder for the category summary cards row on Home screen.
 */
@Composable
fun CategoryCardsSkeleton(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(115.dp)
                .skeleton(shape = RoundedCornerShape(20.dp))
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(115.dp)
                .skeleton(shape = RoundedCornerShape(20.dp))
        )
    }
}

/**
 * Skeleton placeholder for a notification item card.
 */
@Composable
fun NotificationCardSkeleton(
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Dimens.CornerRadiusMedium),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimens.PaddingMedium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Notification icon placeholder
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .skeleton(shape = CircleShape)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                // Title line
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.5f)
                        .height(16.dp)
                        .skeleton(shape = RoundedCornerShape(4.dp))
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Subtitle/Body line
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .height(13.dp)
                        .skeleton(shape = RoundedCornerShape(4.dp))
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Timestamp
                Box(
                    modifier = Modifier
                        .width(60.dp)
                        .height(11.dp)
                        .skeleton(shape = RoundedCornerShape(4.dp))
                )
            }
        }
    }
}

@Preview(name = "Light Mode", showBackground = true)
@Preview(name = "Dark Mode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SkeletonLoaderPreview() {
    UTHTodoTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TodayProgressCardSkeleton()
            CategoryCardsSkeleton()
            TaskCardSkeleton()
            NotificationCardSkeleton()
        }
    }
}
