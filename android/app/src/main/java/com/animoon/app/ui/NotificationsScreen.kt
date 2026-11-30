package com.animoon.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.animoon.app.R
import com.animoon.app.data.Net
import com.animoon.app.data.NotificationItem
import com.animoon.app.data.Session
import com.animoon.app.data.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NotificationsViewModel : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<NotificationItem>>>(UiState.Loading)
    val state: StateFlow<UiState<List<NotificationItem>>> = _state.asStateFlow()

    init { load() }

    fun load() {
        viewModelScope.launch {
            _state.value = UiState.Loading
            _state.value = try {
                UiState.Success(Net.api.notifications(0))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                UiState.Error(e.message ?: "error")
            }
        }
    }
}

@Composable
fun NotificationsScreen(onBack: () -> Unit, onAnime: (Int) -> Unit, vm: NotificationsViewModel = viewModel()) {
    val me by Session.user.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.notif_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (me == null) {
            Text(
                stringResource(R.string.comment_login),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        } else when (val s = state) {
            UiState.Loading -> CenterLoading()
            is UiState.Error -> ErrorView(onRetry = vm::load)
            is UiState.Success -> if (s.data.isEmpty()) {
                Text(
                    stringResource(R.string.notif_empty),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            } else LazyColumn {
                items(s.data, key = { it.id }) { n ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = n.animeId != null) { n.animeId?.let(onAnime) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(n.title, fontWeight = FontWeight.SemiBold)
                        Text(n.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
