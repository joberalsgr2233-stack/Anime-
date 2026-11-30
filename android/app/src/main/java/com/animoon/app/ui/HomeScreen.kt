package com.animoon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.animoon.app.R
import com.animoon.app.data.AnimeCard
import com.animoon.app.data.HomeResponse
import com.animoon.app.data.NewsItem
import com.animoon.app.data.UiState
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(onAnime: (Int) -> Unit, onEpisode: (Int) -> Unit, onNotifications: () -> Unit, vm: HomeViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val news by vm.news.collectAsStateWithLifecycle()
    when (val s = state) {
        UiState.Loading -> CenterLoading()
        is UiState.Error -> ErrorView(onRetry = vm::load)
        is UiState.Success -> HomeContent(s.data, news, onAnime, onEpisode, onNotifications)
    }
}

@Composable
private fun HomeContent(
    h: HomeResponse,
    news: List<NewsItem>,
    onAnime: (Int) -> Unit,
    onEpisode: (Int) -> Unit,
    onNotifications: () -> Unit,
) {
    var openNews by remember { mutableStateOf<NewsItem?>(null) }
    openNews?.let { NewsDialog(it) { openNews = null } }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Wordmark()
                IconButton(onClick = onNotifications) { Icon(Icons.Filled.Notifications, stringResource(R.string.notif_title)) }
            }
        }
        if (h.featured.isNotEmpty()) item { FeaturedBanner(h.featured, onAnime) }
        if (news.isNotEmpty()) newsSection(news) { openNews = it }

        if (h.recommended.isNotEmpty()) animeRow(R.string.home_recommended, h.recommended, onAnime)

        if (h.latestEpisodes.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.home_latest)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(h.latestEpisodes, key = { it.episodeId }) { ep ->
                        EpisodeCard(ep, Modifier.width(200.dp)) { onEpisode(ep.episodeId) }
                    }
                }
            }
        }
        if (h.trending.isNotEmpty()) animeRow(R.string.home_trending, h.trending, onAnime)
        if (h.seasonal.isNotEmpty()) animeRow(R.string.home_seasonal, h.seasonal, onAnime)
        if (h.topRated.isNotEmpty()) animeRow(R.string.home_top_rated, h.topRated, onAnime)
        if (h.ongoing.isNotEmpty()) animeRow(R.string.home_ongoing, h.ongoing, onAnime)
        if (h.completed.isNotEmpty()) animeRow(R.string.home_completed, h.completed, onAnime)
    }
}

private fun LazyListScope.animeRow(titleRes: Int, list: List<AnimeCard>, onAnime: (Int) -> Unit) {
    item { SectionHeader(stringResource(titleRes)) }
    item {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(list, key = { it.id }) { a -> PosterCard(a, Modifier.width(120.dp)) { onAnime(a.id) } }
        }
    }
}

@Composable
private fun FeaturedBanner(items: List<AnimeCard>, onAnime: (Int) -> Unit) {
    val pager = rememberPagerState { items.size }
    LaunchedEffect(items.size) {
        while (items.size > 1) {
            delay(5000)
            pager.animateScrollToPage((pager.currentPage + 1) % items.size)
        }
    }
    Box(Modifier.padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(220.dp)) { i ->
            val a = items[i]
            Box(Modifier.fillMaxSize().clickable { onAnime(a.id) }) {
                AsyncImage(a.bannerUrl ?: a.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0xE60B0B12)))
                    )
                )
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(
                        a.localizedTitle(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (a.rating > 0) RatingBadge(a.rating)
                        Text(statusLabel(a.status), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (items.size > 1) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)) {
                repeat(items.size) { i ->
                    val on = pager.currentPage == i
                    Box(
                        Modifier.padding(2.dp).size(if (on) 8.dp else 6.dp).clip(CircleShape)
                            .background(if (on) Violet else Color.White.copy(alpha = 0.4f))
                    )
                }
            }
        }
    }
}
