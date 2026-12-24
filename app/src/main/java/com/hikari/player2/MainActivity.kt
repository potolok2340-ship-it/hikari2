package com.hikari.player2

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

val SpotifyBlack = Color(0xFF121212)
val SpotifyDark = Color(0xFF181818)
val SpotifyCard = Color(0xFF282828)
val HikariAccent = Color(0xFF1DB954)
val SpotifyGray = Color(0xFFB3B3B3)

class MainActivity : ComponentActivity() {

    private lateinit var player: ExoPlayer

    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            val items = uris.map { MediaItem.fromUri(it) }
            // Ключевое: устанавливаем весь плейлист и стартуем с 0
            player.setMediaItems(items, 0, 0)
            player.prepare()
            player.play()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        player = ExoPlayer.Builder(this).build()

        // Автоматическое переключение по кругу (можно убрать, если не нужно)
        player.repeatMode = Player.REPEAT_MODE_ALL

        // Слушатель, который страхует переключение
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Если после перехода плеер не играет — принудительно запускаем
                if (mediaItem != null && !player.isPlaying) {
                    player.play()
                }
            }
        })

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = SpotifyBlack,
                surface = SpotifyDark,
                primary = HikariAccent
            )) {
                AppScreen(
                    player = player,
                    onPickFiles = { pickFiles.launch(arrayOf("*/*")) }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        player.release()
    }
}

@Composable
fun AppScreen(player: ExoPlayer, onPickFiles: () -> Unit) {

    var currentTitle by remember { mutableStateOf("Ничего не играет") }
    var isPlaying by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableStateOf(-1) }
    var showFullPlayer by remember { mutableStateOf(false) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentTitle = mediaItem?.localConfiguration?.uri?.lastPathSegment
                    ?: mediaItem?.mediaMetadata?.title?.toString()
                    ?: "Неизвестный трек"
                currentIndex = player.currentMediaItemIndex

                // Страховка: если плеер встал в IDLE после перехода — готовим и играем
                if (player.playbackState == Player.STATE_IDLE && player.currentMediaItem != null) {
                    player.prepare()
                    player.play()
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    Scaffold(
        containerColor = SpotifyBlack,
        bottomBar = {
            Column {
                MiniPlayer(
                    title = currentTitle,
                    isPlaying = isPlaying,
                    onPlayPause = { if (isPlaying) player.pause() else player.play() },
                    onNext = { player.seekToNextMediaItem() },
                    onExpand = { showFullPlayer = true }
                )
                BottomNav()
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            item {
                Spacer(Modifier.height(16.dp))
                Text("Hikari 2", color = Color.White,
                    fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Добрый вечер", color = SpotifyGray, fontSize = 14.sp)
                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = onPickFiles,
                    colors = ButtonDefaults.buttonColors(containerColor = HikariAccent),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, null, tint = Color.Black)
                    Spacer(Modifier.width(8.dp))
                    Text("Добавить файлы", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(24.dp))
                Text("Плейлист", color = Color.White,
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
            }

            val count = player.mediaItemCount
            items(count) { i ->
                val item = player.getMediaItemAt(i)
                val name = item.localConfiguration?.uri?.lastPathSegment ?: "Трек ${i + 1}"
                val selected = i == currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) SpotifyCard else Color.Transparent)
                        .clickable {
                            player.seekTo(i, 0)
                            player.play()
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (selected && isPlaying) Icons.Default.MusicNote else Icons.Default.Audiotrack,
                        null,
                        tint = if (selected) HikariAccent else SpotifyGray
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(name, color = Color.White, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }

            item { Spacer(Modifier.height(100.dp)) }
        }
    }

    if (showFullPlayer) {
        FullPlayer(
            title = currentTitle,
            isPlaying = isPlaying,
            onPlayPause = { if (isPlaying) player.pause() else player.play() },
            onNext = { player.seekToNextMediaItem() },
            onPrev = { player.seekToPreviousMediaItem() },
            onClose = { showFullPlayer = false }
        )
    }
}

@Composable
fun MiniPlayer(
    title: String,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onExpand: () -> Unit
) {
    Surface(color = SpotifyCard, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .clickable { onExpand() }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(HikariAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.MusicNote, null, tint = Color.Black)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text("Hikari 2", color = SpotifyGray, fontSize = 12.sp)
            }
            IconButton(onClick = onPlayPause) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    null, tint = Color.White
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, null, tint = Color.White)
            }
        }
    }
}

@Composable
fun BottomNav() {
    NavigationBar(containerColor = SpotifyDark) {
        NavigationBarItem(
            selected = true, onClick = {},
            icon = { Icon(Icons.Default.Home, null) },
            label = { Text("Главная") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color.White,
                selectedTextColor = Color.White,
                indicatorColor = SpotifyCard
            )
        )
        NavigationBarItem(
            selected = false, onClick = {},
            icon = { Icon(Icons.Default.Search, null) },
            label = { Text("Поиск") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color.White,
                selectedTextColor = Color.White,
                unselectedIconColor = SpotifyGray,
                unselectedTextColor = SpotifyGray,
                indicatorColor = SpotifyCard
            )
        )
        NavigationBarItem(
            selected = false, onClick = {},
            icon = { Icon(Icons.Default.LibraryMusic, null) },
            label = { Text("Библиотека") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color.White,
                selectedTextColor = Color.White,
                unselectedIconColor = SpotifyGray,
                unselectedTextColor = SpotifyGray,
                indicatorColor = SpotifyCard
            )
        )
    }
}

@Composable
fun FullPlayer(
    title: String,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onClose: () -> Unit
) {
    Surface(color = SpotifyBlack, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.White)
                }
                Spacer(Modifier.weight(1f))
                Text("Сейчас играет", color = Color.White, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {}) {
                    Icon(Icons.Default.MoreVert, null, tint = Color.White)
                }
            }

            Spacer(Modifier.height(40.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SpotifyCard),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.MusicNote, null,
                    tint = HikariAccent, modifier = Modifier.size(120.dp))
            }

            Spacer(Modifier.height(32.dp))
            Text(title, color = Color.White, fontSize = 22.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text("Hikari 2", color = SpotifyGray, fontSize = 14.sp)

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onPrev, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipPrevious, null,
                        tint = Color.White, modifier = Modifier.size(40.dp))
                }
                FloatingActionButton(
                    onClick = onPlayPause,
                    containerColor = HikariAccent,
                    modifier = Modifier.size(72.dp)
                ) {
                    Icon(
                        if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        null, tint = Color.Black, modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipNext, null,
                        tint = Color.White, modifier = Modifier.size(40.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
