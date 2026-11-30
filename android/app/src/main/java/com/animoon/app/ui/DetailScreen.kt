package com.animoon.app.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.compose.AsyncImage
import com.animoon.app.R
import com.animoon.app.data.AnimeDetail
import com.animoon.app.data.EpisodeItem
import com.animoon.app.data.Session
import com.animoon.app.data.UiState

@Composable
fun DetailScreen(id: Int, onBack: () -> Unit, onEpisode: (Int) -> Unit, onLogin: () -> Unit) {
    val vm: DetailViewModel = viewModel(key = "detail$id", factory = viewModelFactory { initializer { DetailViewModel(id) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { vm.events.collect { Toast.makeText(ctx, ctx.getString(it), Toast.LENGTH_SHORT).show() } }
    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            UiState.Loading -> CenterLoading()
            is UiState.Error -> ErrorView(onRetry = vm::load)
            is UiState.Success -> DetailContent(s.data, vm, onEpisode, onLogin)
        }
        IconButton(
            onClick = onBack,
            modifier = Modifier.padding(8.dp).clip(CircleShape).background(Color(0x99000000)),
        ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White) }
    }
}

private fun AnimeDetail.titleFor(isAr: Boolean): String? =
    if (isAr) titleAr ?: titleEn ?: titleJp else titleEn ?: titleAr ?: titleJp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(a: AnimeDetail, vm: DetailViewModel, onEpisode: (Int) -> Unit, onLogin: () -> Unit) {
    val isAr = LocalConfiguration.current.locales[0].language == "ar"
    val synopsis = if (isAr) a.synopsisAr ?: a.synopsisEn else a.synopsisEn ?: a.synopsisAr
    var expanded by remember { mutableStateOf(false) }
    val user by vm.user.collectAsStateWithLifecycle()
    val comments by vm.comments.collectAsStateWithLifecycle()
    val posting by vm.posting.collectAsStateWithLifecycle()
    val me by Session.user.collectAsStateWithLifecycle()
    val loggedIn = me != null
    var showRate by remember { mutableStateOf(false) }
    var reportId by remember { mutableStateOf<Int?>(null) }
    if (showRate) RateDialog(user.score, onPick = { vm.rate(it); showRate = false }, onDismiss = { showRate = false })
    reportId?.let { cid -> ReportDialog(onConfirm = { vm.report(cid); reportId = null }, onDismiss = { reportId = null }) }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Box(Modifier.fillMaxWidth().height(230.dp)) {
                AsyncImage(a.bannerUrl ?: a.posterUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Ink))))
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AsyncImage(
                    a.posterUrl, null,
                    Modifier.width(110.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentScale = ContentScale.Crop,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(a.titleFor(isAr) ?: "", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    val alt = listOfNotNull(a.titleJp, a.titleEn, a.titleAr).firstOrNull { it != a.titleFor(isAr) }
                    if (alt != null) Text(alt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (a.rating > 0) RatingBadge(a.rating)
                        Text(statusLabel(a.status), style = MaterialTheme.typography.labelMedium, color = Violet)
                        a.year?.let { Text("$it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    a.totalEpisodes?.let {
                        Text(stringResource(R.string.episodes_count, it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item { ActionRow(user, loggedIn, vm::toggleFavorite, vm::toggleWatchlist, { showRate = true }, onLogin) }
        if (a.genres.isNotEmpty()) item {
            FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                a.genres.forEach { g -> AssistChip(onClick = {}, label = { Text(if (isAr) g.nameAr else g.nameEn) }) }
            }
        }
        item { SectionHeader(stringResource(R.string.synopsis)) }
        item {
            Text(
                synopsis ?: stringResource(R.string.no_synopsis),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 16.dp).clickable { expanded = !expanded },
            )
        }
        if (a.characters.isNotEmpty()) {
            item { SectionHeader(stringResource(R.string.characters)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(a.characters) { c ->
                        Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(
                                c.imageUrl, null,
                                Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                                contentScale = ContentScale.Crop,
                            )
                            Text(c.name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
        item { SectionHeader(stringResource(R.string.episodes)) }
        if (a.episodes.isEmpty()) {
            item { Text(stringResource(R.string.no_episodes), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp)) }
        } else {
            val multiSeason = a.episodes.map { it.seasonNumber }.distinct().size > 1
            var lastSeason = -1
            a.episodes.forEach { ep ->
                if (multiSeason && ep.seasonNumber != lastSeason) {
                    lastSeason = ep.seasonNumber
                    item(key = "season${ep.seasonNumber}") {
                        Text(stringResource(R.string.season_n, ep.seasonNumber), style = MaterialTheme.typography.titleSmall, color = Violet, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                }
                item(key = "ep${ep.id}") { EpisodeRow(ep) { onEpisode(ep.id) } }
            }
        }
        commentsSection(comments, loggedIn, posting, vm::postComment, onLogin) { reportId = it }
    }
}

@Composable
private fun EpisodeRow(ep: EpisodeItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            ep.thumbnailUrl, null,
            Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Column {
            Text(stringResource(R.string.episode_n, ep.number), fontWeight = FontWeight.SemiBold)
            ep.title?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            ep.durationSec?.let { Text("${it / 60} min", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
