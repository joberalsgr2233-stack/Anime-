package com.animoon.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.animoon.app.R

fun LazyListScope.friendsSection(st: ProfileState, vm: ProfileViewModel, onAnime: (Int) -> Unit) {
    item { AddFriendRow(vm::addFriend) }

    val incoming = st.friends.filter { it.status == "pending" && it.incoming }
    if (incoming.isNotEmpty()) {
        item { SectionHeader(stringResource(R.string.friends_requests)) }
        items(incoming, key = { "fr${it.username}" }) { f ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(f.username, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Button(onClick = { vm.acceptFriend(f.username) }) { Text(stringResource(R.string.friend_accept)) }
            }
        }
    }

    val others = st.friends.filter { !(it.status == "pending" && it.incoming) }
    if (others.isNotEmpty()) {
        item { SectionHeader(stringResource(R.string.profile_friends)) }
        items(others, key = { "fo${it.username}" }) { f ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(f.username, fontWeight = FontWeight.SemiBold)
                if (f.status == "pending") Text(stringResource(R.string.friend_pending), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    item { SectionHeader(stringResource(R.string.friends_activity)) }
    if (st.friendActivity.isEmpty()) {
        item {
            Text(
                stringResource(R.string.empty_list),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
    items(st.friendActivity) { a ->
        Row(
            Modifier.fillMaxWidth().clickable { onAnime(a.animeId) }.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                a.posterUrl, null,
                Modifier.width(44.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop,
            )
            Column {
                Text(a.username, fontWeight = FontWeight.Bold, color = Violet, style = MaterialTheme.typography.labelLarge)
                Text("${a.localizedTitle()} · ${stringResource(R.string.episode_n, a.number)}", maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AddFriendRow(onAdd: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            name, { name = it }, Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp),
            placeholder = { Text(stringResource(R.string.friends_add_hint)) },
        )
        Button(enabled = name.isNotBlank(), onClick = { onAdd(name); name = "" }) { Text(stringResource(R.string.friends_add)) }
    }
}
