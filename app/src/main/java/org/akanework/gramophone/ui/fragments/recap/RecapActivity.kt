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

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.gramophoneApplication
import org.akanework.gramophone.logic.recap.RecapArtistStat
import org.akanework.gramophone.logic.recap.RecapGenreStat
import org.akanework.gramophone.logic.recap.RecapPeriod
import org.akanework.gramophone.logic.recap.RecapRepository
import org.akanework.gramophone.logic.recap.RecapShareImage
import org.akanework.gramophone.logic.recap.RecapSongStat
import org.akanework.gramophone.logic.recap.RecapSummary
import org.akanework.gramophone.logic.recap.formatHours
import org.akanework.gramophone.logic.recap.heroTitleRes
import org.akanework.gramophone.ui.BaseComposeActivity
import org.akanework.gramophone.ui.GramophoneTheme

/**
 * The listening recap.
 *
 * A full screen, swipeable recap with one page for the listening time, the top songs, the top
 * artists and the top genres, and a share action that turns it into an image.
 */
class RecapActivity : BaseComposeActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val period = intent?.getStringExtra(EXTRA_PERIOD)?.let { name ->
            RecapPeriod.entries.firstOrNull { it.name == name }
        } ?: RecapPeriod.DEFAULT
        setContent {
            GramophoneTheme {
                RecapScreen(initialPeriod = period, onBack = { finish() })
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

private const val PAGE_COUNT = 4

@Composable
private fun RecapScreen(initialPeriod: RecapPeriod, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf(initialPeriod) }
    var summary by remember { mutableStateOf<RecapSummary?>(null) }
    var loading by remember { mutableStateOf(true) }
    val pagerState = rememberPagerState(pageCount = { PAGE_COUNT })

    LaunchedEffect(period) {
        loading = true
        summary = withContext(Dispatchers.Default) {
            val idMap = runCatching {
                context.gramophoneApplication.reader.idMapFlow.first()
            }.getOrDefault(emptyMap())
            val pathMap = runCatching {
                context.gramophoneApplication.reader.pathMapFlow.first()
            }.getOrDefault(emptyMap())
            val resolver = RecapRepository.libraryResolver(idMap, pathMap)
            val sessions = RecapRepository(context).use {
                it.getSessions(period.bounds(System.currentTimeMillis()))
            }
            RecapRepository.aggregate(sessions, resolver)
        }
        loading = false
        pagerState.scrollToPage(0)
    }

    val current = summary
    val hasContent = !loading && current != null && current.totalMs > 0L
    val colors = pageGradient(period, pagerState.currentPage)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(listOf(colors.first, colors.second)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = Color.White
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = {
                        val toShare = summary ?: return@IconButton
                        if (toShare.totalMs == 0L) return@IconButton
                        scope.launch {
                            RecapShareImage.create(context, period, toShare)
                                .onSuccess { uri ->
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "image/png"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(
                                            Intent.createChooser(
                                                intent,
                                                context.getString(
                                                    R.string.recap_share_image_chooser
                                                )
                                            )
                                        )
                                    }
                                }
                                .onFailure {
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            R.string.recap_share_image_failed,
                                            it.message ?: it.javaClass.simpleName
                                        ),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                        }
                    },
                    enabled = hasContent
                ) {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = stringResource(R.string.recap_share_action),
                        tint = if (hasContent) Color.White else Color.White.copy(alpha = 0.4f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (option in RecapPeriod.entries) {
                    FilterChip(
                        selected = option == period,
                        onClick = { period = option },
                        label = { Text(stringResource(option.labelRes())) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.16f),
                            labelColor = Color.White,
                            selectedContainerColor = Color.White,
                            selectedLabelColor = Color.Black
                        )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when {
                    loading -> CenteredText(stringResource(R.string.recap_loading))
                    current == null || current.totalMs == 0L ->
                        CenteredText(stringResource(R.string.recap_empty))

                    else -> HorizontalPager(state = pagerState) { page ->
                        when (page) {
                            0 -> HeroPage(period, current)
                            1 -> SongsPage(current)
                            2 -> ArtistsPage(current)
                            else -> GenresPage(current)
                        }
                    }
                }
            }

            if (hasContent) {
                PageIndicator(pagerState.currentPage)
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CenteredText(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            modifier = Modifier.padding(32.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun HeroPage(period: RecapPeriod, summary: RecapSummary) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            stringResource(period.heroTitleRes()),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(Modifier.height(28.dp))
        Text(
            formatHours(LocalContext.current, summary.totalHours),
            fontSize = 88.sp,
            lineHeight = 96.sp,
            fontWeight = FontWeight.Black,
            color = Color.White
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.recap_total_plays, summary.totalPlays),
            style = MaterialTheme.typography.titleMedium,
            color = Color.White.copy(alpha = 0.82f)
        )
    }
}

@Composable
private fun SongsPage(summary: RecapSummary) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            PageTitle(stringResource(R.string.recap_top_songs))
        }
        itemsIndexed(summary.topSongs, key = { _, item -> item.key }) { index, song ->
            SongRow(index + 1, song)
        }
    }
}

@Composable
private fun SongRow(rank: Int, song: RecapSongStat) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$rank",
            modifier = Modifier.width(34.dp),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White.copy(alpha = 0.6f)
        )
        if (song.artworkUri != null) {
            AsyncImage(
                model = song.artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.15f))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_default_cover),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title.ifBlank { stringResource(R.string.recap_unknown_title) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                song.artist.ifBlank { stringResource(R.string.recap_unknown_artist) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.75f)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.recap_plays, song.plays),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.9f)
        )
    }
}

@Composable
private fun ArtistsPage(summary: RecapSummary) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            PageTitle(stringResource(R.string.recap_top_artists))
        }
        itemsIndexed(summary.topArtists, key = { _, item -> item.name }) { index, artist ->
            ArtistRow(index + 1, artist)
        }
    }
}

@Composable
private fun ArtistRow(rank: Int, artist: RecapArtistStat) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "$rank",
            modifier = Modifier.width(44.dp),
            fontSize = 32.sp,
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = 0.55f)
        )
        Text(
            artist.name.ifBlank { stringResource(R.string.recap_unknown_artist) },
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(Modifier.width(12.dp))
        Text(
            stringResource(R.string.recap_plays, artist.plays),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White.copy(alpha = 0.9f)
        )
    }
}

@Composable
private fun GenresPage(summary: RecapSummary) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            PageTitle(stringResource(R.string.recap_top_genres))
        }
        itemsIndexed(summary.topGenres, key = { _, item -> item.name }) { _, genre ->
            GenreCard(genre)
        }
    }
}

@Composable
private fun GenreCard(genre: RecapGenreStat) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                genre.name.ifBlank { stringResource(R.string.recap_unknown_genre) },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Text(
                stringResource(R.string.recap_plays, genre.plays),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.9f)
            )
        }
        val topSong = genre.topSong
        if (topSong != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (topSong.artworkUri != null) {
                    AsyncImage(
                        model = topSong.artworkUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.15f))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.15f))
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        topSong.title.ifBlank { stringResource(R.string.recap_unknown_title) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Text(
                        topSong.artist.ifBlank { stringResource(R.string.recap_unknown_artist) },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(
        text,
        modifier = Modifier.padding(bottom = 6.dp),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = Color.White
    )
}

@Composable
private fun PageIndicator(current: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in 0 until PAGE_COUNT) {
            val active = index == current
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .size(if (active) 9.dp else 7.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (active) 1f else 0.45f))
            )
        }
    }
}

private fun pageGradient(period: RecapPeriod, page: Int): Pair<Color, Color> {
    val raw = when (page) {
        0 -> RecapShareImage.gradientColors(period)
        1 -> intArrayOf(0xFF00A86B.toInt(), 0xFF00695C.toInt())
        2 -> intArrayOf(0xFFE8512E.toInt(), 0xFFB0004E.toInt())
        else -> intArrayOf(0xFF9B1BEA.toInt(), 0xFF4A148C.toInt())
    }
    return Color(raw[0]) to Color(raw[1])
}

private fun RecapPeriod.labelRes(): Int = when (this) {
    RecapPeriod.MONTH -> R.string.recap_period_month
    RecapPeriod.QUARTER -> R.string.recap_period_quarter
    RecapPeriod.YEAR -> R.string.recap_period_year
    RecapPeriod.ALL_TIME -> R.string.recap_period_all_time
}
