package com.animoon.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.animoon.app.R
import java.util.Calendar

@Composable
fun LibraryScreen(onAnime: (Int) -> Unit, vm: LibraryViewModel = viewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val genres by vm.genres.collectAsStateWithLifecycle()
    var showFilters by remember { mutableStateOf(false) }
    val isAr = LocalConfiguration.current.locales[0].language == "ar"
    val gridState = rememberLazyGridState()

    val nearEnd by remember {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= st.items.size - 6
        }
    }
    LaunchedEffect(nearEnd, st.items.size) { if (nearEnd) vm.loadMore() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = st.query,
                onValueChange = vm::setQuery,
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (st.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) {
                        Icon(Icons.Filled.Close, stringResource(R.string.clear))
                    }
                },
            )
            BadgedBox(badge = { if (st.activeFilters > 0) Badge { Text("${st.activeFilters}") } }) {
                FilledTonalIconButton(onClick = { showFilters = true }) {
                    Icon(Icons.Filled.FilterList, stringResource(R.string.filters))
                }
            }
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(st.genre == null, { vm.setGenre(null) }, { Text(stringResource(R.string.all)) }) }
            items(genres, key = { it.id }) { g ->
                FilterChip(st.genre == g.slug, { vm.setGenre(g.slug) }, { Text(if (isAr) g.nameAr else g.nameEn) })
            }
        }
        Spacer(Modifier.height(8.dp))

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(110.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(st.items, key = { it.id }) { a -> PosterCard(a, Modifier.fillMaxWidth()) { onAnime(a.id) } }
                if (st.loading && st.items.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
            }
            when {
                st.loading && st.items.isEmpty() -> CenterLoading()
                st.error != null && st.items.isEmpty() -> ErrorView(onRetry = vm::retry)
                !st.loading && st.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showFilters) FilterSheet(st, vm) { showFilters = false }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(s: LibraryState, vm: LibraryViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.filter_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                TextButton(onClick = vm::clearFilters) { Text(stringResource(R.string.clear)) }
            }

            Text(stringResource(R.string.filter_status), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.status == null, { vm.setStatus(null) }, { Text(stringResource(R.string.all)) })
                listOf("ongoing", "completed", "upcoming").forEach { st ->
                    FilterChip(s.status == st, { vm.setStatus(st) }, { Text(statusLabel(st)) })
                }
            }

            Text(stringResource(R.string.filter_sort), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "new" to R.string.sort_new, "rating" to R.string.sort_rating,
                    "views" to R.string.sort_views, "year" to R.string.sort_year,
                ).forEach { (key, label) ->
                    FilterChip(s.sort == key, { vm.setSort(key) }, { Text(stringResource(label)) })
                }
            }

            Text(stringResource(R.string.filter_rating), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.minRating == null, { vm.setMinRating(null) }, { Text(stringResource(R.string.all)) })
                listOf(6, 7, 8, 9).forEach { r ->
                    FilterChip(s.minRating == r.toDouble(), { vm.setMinRating(r.toDouble()) }, { Text(stringResource(R.string.rating_min, r)) })
                }
            }

            Text(stringResource(R.string.filter_year), style = MaterialTheme.typography.titleSmall)
            val cy = remember { Calendar.getInstance().get(Calendar.YEAR) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.year == null, { vm.setYear(null) }, { Text(stringResource(R.string.all)) })
                (cy downTo cy - 9).forEach { y ->
                    FilterChip(s.year == y, { vm.setYear(y) }, { Text("$y") })
                }
            }
        }
    }
}
