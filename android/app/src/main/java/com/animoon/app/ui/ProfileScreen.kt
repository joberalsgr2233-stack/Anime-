package com.animoon.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.animoon.app.R
import com.animoon.app.data.AnimeCard
import com.animoon.app.data.HistoryItem
import com.animoon.app.data.Session

@Composable
fun ProfileScreen(onAnime: (Int) -> Unit, onEpisode: (Int) -> Unit, onDownloads: () -> Unit, vm: ProfileViewModel = viewModel()) {
    val user by Session.user.collectAsStateWithLifecycle()
    val me = user ?: run { AuthScreen(); return }
    val st by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.events.collect { Toast.makeText(ctx, ctx.getString(it), Toast.LENGTH_SHORT).show() } }
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(me.id) { vm.load() }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(Violet), contentAlignment = Alignment.Center) {
                    Text(me.username.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text(me.username, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(me.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDownloads) { Icon(Icons.Filled.Download, stringResource(R.string.downloads_title)) }
                TextButton(onClick = { Session.logout() }) { Text(stringResource(R.string.auth_logout)) }
            }
        }

        if (st.loading) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
        } else if (st.error) {
            item { Box(Modifier.fillMaxWidth().height(240.dp)) { ErrorView(onRetry = vm::load) } }
        } else {
            st.stats?.let { s ->
                item {
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatCard(s.episodesCompleted.toString(), stringResource(R.string.stats_episodes), Modifier.weight(1f))
                        StatCard("%.1f".format(s.hoursWatched), stringResource(R.string.stats_hours), Modifier.weight(1f))
                        StatCard(s.favorites.toString(), stringResource(R.string.stats_favorites), Modifier.weight(1f))
                    }
                }
            }

            if (st.continueWatching.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.profile_continue)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(st.continueWatching, key = { it.episodeId }) { c -> ContinueCard(c) { onEpisode(c.episodeId) } }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                TabRow(selectedTabIndex = tab, containerColor = Ink) {
                    listOf(R.string.profile_favorites, R.string.profile_watchlist, R.string.profile_history, R.string.profile_friends).forEachIndexed { i, r ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(r), maxLines = 1) })
                    }
                }
            }

            when (tab) {
                0 -> animeList(st.favorites, onAnime)
                1 -> animeList(st.watchlist, onAnime)
                2 -> {
                    if (st.history.isEmpty()) item { EmptyHint() }
                    items(st.history, key = { "h${it.episodeId}" }) { h -> HistoryRow(h) { onEpisode(h.episodeId) } }
                }
                else -> friendsSection(st, vm, onAnime)
            }
        }
    }
}

private fun LazyListScope.animeList(list: List<AnimeCard>, onAnime: (Int) -> Unit) {
    if (list.isEmpty()) item { EmptyHint() }
    items(list, key = { "a${it.id}" }) { a ->
        Row(
            Modifier.fillMaxWidth().clickable { onAnime(a.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                a.posterUrl, null,
                Modifier.width(56.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(a.localizedTitle(), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (a.rating > 0) RatingBadge(a.rating)
                    Text(statusLabel(a.status), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun EmptyHint() {
    Text(
        stringResource(R.string.empty_list),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Violet)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
private fun ContinueCard(h: HistoryItem, onClick: () -> Unit) {
    Column(Modifier.width(200.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(h.thumbnailUrl ?: h.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (h.durationSec > 0) {
                LinearProgressIndicator(
                    progress = { (h.positionSec.toFloat() / h.durationSec).coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                )
            }
        }
        Text(
            "${h.localizedTitle()} · ${stringResource(R.string.episode_n, h.number)}",
            maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
private fun HistoryRow(h: HistoryItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(h.thumbnailUrl ?: h.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (h.durationSec > 0) {
                LinearProgressIndicator(
                    progress = { if (h.completed) 1f else (h.positionSec.toFloat() / h.durationSec).coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                )
            }
        }
        Column {
            Text(h.localizedTitle(), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.episode_n, h.number), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
