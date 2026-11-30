package com.animoon.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.animoon.app.R
import com.animoon.app.data.CommentItem
import com.animoon.app.data.UserState

@Composable
fun ActionRow(
    user: UserState,
    loggedIn: Boolean,
    onFavorite: () -> Unit,
    onWatchlist: () -> Unit,
    onRate: () -> Unit,
    onLogin: () -> Unit,
) {
    fun gate(f: () -> Unit): () -> Unit = { if (loggedIn) f() else onLogin() }
    val rateLabel = user.score?.let { stringResource(R.string.rate_yours, it) } ?: stringResource(R.string.action_rate)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ActionButton(
            if (user.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            stringResource(R.string.action_favorite), user.favorite, Modifier.weight(1f), gate(onFavorite),
        )
        ActionButton(
            if (user.watchlist) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
            stringResource(R.string.action_watchlater), user.watchlist, Modifier.weight(1f), gate(onWatchlist),
        )
        ActionButton(
            if (user.score != null) Icons.Filled.Star else Icons.Filled.StarBorder,
            rateLabel, user.score != null, Modifier.weight(1f), gate(onRate),
        )
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val pad = PaddingValues(horizontal = 8.dp)
    if (active) {
        FilledTonalButton(onClick, modifier, contentPadding = pad) {
            Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        }
    } else {
        OutlinedButton(onClick, modifier, contentPadding = pad) {
            Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RateDialog(current: Int?, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rate_title)) },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..10).forEach { n -> FilterChip(current == n, { onPick(n) }, { Text("$n") }) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun ReportDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_title)) },
        text = { Text(stringResource(R.string.report_confirm)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.report_action)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

fun LazyListScope.commentsSection(
    comments: List<CommentItem>,
    loggedIn: Boolean,
    posting: Boolean,
    onPost: (String) -> Unit,
    onLogin: () -> Unit,
    onReport: (Int) -> Unit,
) {
    item { SectionHeader(stringResource(R.string.comments)) }
    item { CommentInput(loggedIn, posting, onPost, onLogin) }
    items(comments, key = { "c${it.id}" }) { c ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(c.username, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Violet)
                Text(c.body, style = MaterialTheme.typography.bodyMedium)
            }
            if (loggedIn) IconButton(onClick = { onReport(c.id) }) {
                Icon(Icons.Filled.Flag, stringResource(R.string.report_action), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CommentInput(loggedIn: Boolean, posting: Boolean, onPost: (String) -> Unit, onLogin: () -> Unit) {
    var text by remember { mutableStateOf("") }
    if (!loggedIn) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.comment_login), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onLogin) { Text(stringResource(R.string.auth_login)) }
        }
    } else {
        OutlinedTextField(
            value = text,
            onValueChange = { if (it.length <= 1000) text = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text(stringResource(R.string.comment_hint)) },
            trailingIcon = {
                IconButton(enabled = text.isNotBlank() && !posting, onClick = { onPost(text); text = "" }) {
                    Icon(Icons.AutoMirrored.Filled.Send, stringResource(R.string.comment_send))
                }
            },
        )
    }
}
