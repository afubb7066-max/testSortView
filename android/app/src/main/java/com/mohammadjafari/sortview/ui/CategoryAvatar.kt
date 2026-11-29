package com.mohammadjafari.sortview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.mohammadjafari.sortview.data.FeedPrefs
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Deterministic palette for the fallback letter circle — Instagram-style
 * story colours, picked by hashing the category PATH so the same category
 * always renders the same circle across sessions and surfaces (and a
 * rename does not silently recolor it).
 */
private val AVATAR_PALETTE = listOf(
    Color(0xFFE53935),
    Color(0xFFFB8C00),
    Color(0xFF43A047),
    Color(0xFF00ACC1),
    Color(0xFF1E88E5),
    Color(0xFF5E35B1),
    Color(0xFFD81B60),
    Color(0xFF6D4C41),
    Color(0xFF546E7A),
    Color(0xFFF4511E),
)

/**
 * v1.3.0: the ONE avatar composable used everywhere a category appears —
 * the Instagram-style send sheet, the 56dp quick dock, the swipe sticker,
 * the swipe hint pills and the setup-screen rows. Contract:
 *
 *  1. if [FeedPrefs.categoryAvatars] holds a picture for the category
 *     (avatarPath != null) and the private file still exists, render it
 *     as a CIRCLE (Coil, ContentScale.Crop);
 *  2. otherwise a coloured circle (path-hash over [AVATAR_PALETTE]) with
 *     the category's first letter — never blank, never a placeholder.
 *
 * The avatar file is an app-private 256×256 JPEG copy (see
 * SortViewModel.setCategoryAvatarImage), so the original gallery picture
 * being moved/deleted can never blank the category profile.
 */
@Composable
internal fun CategoryAvatar(
    categoryPath: String,
    name: String,
    avatarPath: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    // File existence is disk I/O — check off the main thread and re-check
    // whenever the mapping points somewhere else.
    val fileOk by produceState(false, avatarPath) {
        value = avatarPath != null &&
            withContext(Dispatchers.IO) { File(avatarPath).isFile }
    }
    if (fileOk && avatarPath != null) {
        SubcomposeAsyncImage(
            model = File(avatarPath),
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
        )
    } else {
        val circle = AVATAR_PALETTE[abs(categoryPath.hashCode()) % AVATAR_PALETTE.size]
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(circle)
                .border(1.dp, Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "#",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.42f).sp,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
        }
    }
}
