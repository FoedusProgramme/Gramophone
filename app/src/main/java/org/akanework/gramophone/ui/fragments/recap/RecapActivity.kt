/*
 *     Copyright (C) 2026 Akane Foundation
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.ui.fragments.recap

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.gramophoneApplication
import org.akanework.gramophone.logic.recap.RecapArtistStat
import org.akanework.gramophone.logic.recap.RecapGenreStat
import org.akanework.gramophone.logic.recap.RecapPeriod
import org.akanework.gramophone.logic.recap.RecapRepository
import org.akanework.gramophone.logic.recap.RecapSession
import org.akanework.gramophone.logic.recap.RecapSettings
import org.akanework.gramophone.logic.recap.RecapSongStat
import org.akanework.gramophone.logic.recap.RecapSummary
import org.akanework.gramophone.logic.recap.formatHours
import org.akanework.gramophone.ui.BaseComposeActivity
import org.akanework.gramophone.ui.GramophoneTheme

/**
 * The listening recap.
 *
 * Shows the top songs, artists and genres of the selected period together with the total
 * listening time.
 */
class RecapActivity : BaseComposeActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val period = intent?.getStringExtra(EXTRA_PERIOD)?.let { name ->
            RecapPeriod.entries.firstOrNull { it.name == name }
        } ?: RecapPeriod.DEFAULT
        setContent {
            GramophoneTheme {
                RecapScreen(period = period, onBack = { finish() })
            }
        }
    }

    companion object {
        /**
         * The extra that holds the period the recap should be opened with.
         */
        const val EXTRA_PERIOD = "org.akanework.gramophone.recap.period"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecapScreen(period: RecapPeriod, onBack: () -> Unit) {
    val context = LocalContext.current
    var selectedPeriod by remember { mutableStateOf(period) }
    var summary by remember { mutableStateOf<RecapSummary?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(selectedPeriod) {
        loading = true
        // Reading the database and aggregating can take a moment, so it must not run on the
        // UI thread.
        summary = withContext(Dispatchers.Default) {
            val idMap = runCatching {
                context.gramophoneApplication.reader.idMapFlow.first()
            }.getOrDefault(emptyMap())
            val pathMap = runCatching {
                context.gramophoneApplication.reader.pathMapFlow.first()
            }.getOrDefault(emptyMap())
            val resolver = RecapRepository.libraryResolver(idMap, pathMap)
            val sessions = RecapRepository(context).use {
                it.getSessions(selectedPeriod.bounds(System.currentTimeMillis()))
            }
            RecapRepository.aggregate(sessions, resolver)
        }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recap)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (option in RecapPeriod.entries) {
                        FilterChip(
                            selected = option == selectedPeriod,
                            onClick = { selectedPeriod = option },
                            label = { Text(stringResource(option.labelRes())) }
                        )
                    }
                }
            }

            val current = summary
            if (loading) {
                item {
                    Text(
                        stringResource(R.string.recap_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else if (current == null || current.totalMs == 0L) {
                item {
                    Text(
                        stringResource(R.string.recap_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                item {
                    ListeningTimeCard(current)
                }
                item {
                    SectionTitle(stringResource(R.string.recap_top_songs))
                }
                items(current.topSongs, key = { it.key }) { song ->
                    SongRow(song)
                }
                item {
                    SectionTitle(stringResource(R.string.recap_top_artists))
                }
                items(current.topArtists, key = { it.name }) { artist ->
                    ArtistRow(artist)
                }
                item {
                    SectionTitle(stringResource(R.string.recap_top_genres))
                }
                items(current.topGenres, key = { it.name }) { genre ->
                    GenreRow(genre)
                }
            }
        }
    }
}

@Composable
private fun ListeningTimeCard(summary: RecapSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                stringResource(R.string.recap_listening_time),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                formatHours(LocalContext.current, summary.totalHours),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.recap_total_plays, summary.totalPlays),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun SongRow(song: RecapSongStat) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(song.artworkUri)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title.ifBlank { stringResource(R.string.recap_unknown_title) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                song.artist.ifBlank { stringResource(R.string.recap_unknown_artist) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.recap_plays, song.plays),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun ArtistRow(artist: RecapArtistStat) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                artist.name.ifBlank { stringResource(R.string.recap_unknown_artist) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.recap_plays, artist.plays),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun GenreRow(genre: RecapGenreStat) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                genre.name.ifBlank { stringResource(R.string.recap_unknown_genre) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.recap_plays, genre.plays),
                style = MaterialTheme.typography.labelLarge
            )
        }
        val topSong = genre.topSong
        if (topSong != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(topSong.artworkUri, small = true)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        topSong.title.ifBlank { stringResource(R.string.recap_unknown_title) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        topSong.artist.ifBlank { stringResource(R.string.recap_unknown_artist) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun Artwork(uri: android.net.Uri?, small: Boolean = false) {
    val size = if (small) 36.dp else 48.dp
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (uri != null) {
            AsyncImage(
                model = uri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_default_cover),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

private fun RecapPeriod.labelRes(): Int = when (this) {
    RecapPeriod.MONTH -> R.string.recap_period_month
    RecapPeriod.QUARTER -> R.string.recap_period_quarter
    RecapPeriod.YEAR -> R.string.recap_period_year
    RecapPeriod.ALL_TIME -> R.string.recap_period_all_time
}
