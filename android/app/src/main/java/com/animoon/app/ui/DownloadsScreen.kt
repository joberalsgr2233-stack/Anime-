package com.animoon.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.animoon.app.R
import com.animoon.app.data.Downloads
import kotlinx.coroutines.delay

@Composable
fun DownloadsScreen(onBack: () -> Unit, onEpisode: (Int) -> Unit) {
    val ctx = LocalContext.current
    val isAr = LocalConfiguration.current.locales[0].language == "ar"
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
    val rows = remember(tick) { Downloads.all(ctx).map { it to Downloads.status(ctx, it) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Text(stringResource(R.string.downloads_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        if (rows.isEmpty()) {
            Text(
                stringResource(R.string.downloads_empty),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(32.dp),
            )
        } else LazyColumn {
            items(rows, key = { it.first.episodeId }) { (e, st) ->
                val name = (if (isAr) e.titleAr ?: e.titleEn else e.titleEn ?: e.titleAr) ?: ""
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = st.done) { onEpisode(e.episodeId) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("$name · ${stringResource(R.string.episode_n, e.number)}", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        when {
                            st.done -> Text(stringResource(R.string.download_done), style = MaterialTheme.typography.bodySmall, color = Violet)
                            st.failed -> Text(stringResource(R.string.download_error), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            else -> LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        }
                    }
                    IconButton(onClick = { Downloads.delete(ctx, e.episodeId); tick++ }) {
                        Icon(Icons.Filled.Delete, stringResource(R.string.delete))
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
