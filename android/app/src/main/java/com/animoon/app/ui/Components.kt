package com.animoon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.animoon.app.R
import com.animoon.app.data.AnimeCard
import com.animoon.app.data.HasTitles
import com.animoon.app.data.LatestEpisode

@Composable
fun HasTitles.localizedTitle(): String {
    val isAr = LocalConfiguration.current.locales[0].language == "ar"
    return (if (isAr) titleAr ?: titleEn ?: titleJp else titleEn ?: titleAr ?: titleJp) ?: ""
}

@Composable
fun statusLabel(status: String): String = stringResource(
    when (status) {
        "completed" -> R.string.status_completed
        "upcoming" -> R.string.status_upcoming
        else -> R.string.status_ongoing
    }
)

@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    Text(
        "ANIMOON",
        modifier = modifier,
        style = TextStyle(
            brush = Brush.linearGradient(listOf(Violet, Pink)),
            fontWeight = FontWeight.Black,
            fontSize = 22.sp,
            letterSpacing = 3.sp,
        ),
    )
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
fun RatingBadge(rating: Double, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Star, null, tint = Color(0xFFFFC107), modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(2.dp))
        Text("%.1f".format(rating), color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun PosterCard(anime: AnimeCard, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(anime.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (anime.rating > 0) RatingBadge(anime.rating, Modifier.align(Alignment.TopStart).padding(6.dp))
        }
        Text(
            anime.localizedTitle(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
fun EpisodeCard(ep: LatestEpisode, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(ep.thumbnailUrl ?: ep.bannerUrl ?: ep.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Text(
                stringResource(R.string.episode_n, ep.number),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                    .clip(RoundedCornerShape(6.dp)).background(Violet).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(
            ep.localizedTitle(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
fun CenterLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun ErrorView(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.error_loading), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
