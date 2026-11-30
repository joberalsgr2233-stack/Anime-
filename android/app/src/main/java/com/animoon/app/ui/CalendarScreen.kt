package com.animoon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.animoon.app.R
import com.animoon.app.data.CalendarDay
import com.animoon.app.data.Net
import com.animoon.app.data.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar

class CalendarViewModel : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<CalendarDay>>>(UiState.Loading)
    val state: StateFlow<UiState<List<CalendarDay>>> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = UiState.Loading
            _state.value = try {
                UiState.Success(Net.api.calendar())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiState.Error(e.message ?: "error")
            }
        }
    }
}

@Composable
fun CalendarScreen(onAnime: (Int) -> Unit, vm: CalendarViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        UiState.Loading -> CenterLoading()
        is UiState.Error -> ErrorView(onRetry = vm::load)
        is UiState.Success -> CalendarContent(s.data, onAnime)
    }
}

@Composable
private fun CalendarContent(days: List<CalendarDay>, onAnime: (Int) -> Unit) {
    val today = remember { Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1 } // 0 = Sunday
    var selected by remember { mutableIntStateOf(today) }
    val locale = LocalConfiguration.current.locales[0]
    val names = remember(locale) { DateFormatSymbols(locale).shortWeekdays } // index 1..7 = Sun..Sat
    val items = days.firstOrNull { it.weekday == selected }?.items.orEmpty()

    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.nav_calendar),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
        ScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp, containerColor = Ink) {
            (0..6).forEach { d ->
                Tab(selected = selected == d, onClick = { selected = d }, text = { Text(names[d + 1], maxLines = 1) })
            }
        }
        if (items.isEmpty()) {
            Text(
                stringResource(R.string.calendar_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(items, key = { it.id }) { a ->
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
                            a.airingTime?.takeIf { it.isNotBlank() }?.let {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.Schedule, null, Modifier.size(16.dp), tint = Violet)
                                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
