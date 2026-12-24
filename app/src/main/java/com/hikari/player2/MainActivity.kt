package com.hikari.player2

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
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
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

val SpotifyBlack = Color(0xFF121212)
val SpotifyDark = Color(0xFF181818)
val SpotifyCard = Color(0xFF282828)
val HikariAccent = Color(0xFF1DB954)
val SpotifyGray = Color(0xFFB3B3B3)

data class Track(val name: String, val uri: Uri, val isVideo: Boolean)

class MainActivity : ComponentActivity() {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val controllerState = mutableStateOf<MediaController?>(null)
    private val tracksState = mutableStateListOf<Track>()

    private val requestPerm = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        scanDevice()
        pushToPlayer()
    }

    private fun connectController() {
        val token = SessionToken(this, ComponentName(this, PlayerService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            controllerState.value = controllerFuture?.get()
            pushToPlayer()
        }, MoreExecutors.directExecutor())
    }

    private fun pushToPlayer() {
        val c = controllerState.value ?: return
        if (tracksState.isEmpty()) return
        val items = tracksState.map { t ->
            MediaItem.Builder()
                .setUri(t.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(t.name)
                        .setArtist("Hikari 2")
                        .build()
                )
                .build()
        }
        if (c.mediaItemCount != items.size) {
            c.setMediaItems(items, 0, 0)
            c.repeatMode = Player.REPEAT_MODE_ALL
            c.prepare()
        }
    }

    private fun scanDevice() {
        tracksState.clear()

        val audioProjection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            audioProjection, null, null,
            MediaStore.Audio.Media.DISPLAY_NAME + " ASC"
        )?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameIdx = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idIdx)
                val name = c.getString(nameIdx) ?: "Аудио"
                val uri = Uri.withAppendedPath(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toString()
                )
                tracksState.add(Track(name, uri, false))
            }
        }

        val videoProjection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME
        )
        contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            videoProjection, null, null,
            MediaStore.Video.Media.DISPLAY_NAME + " ASC"
        )?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idIdx)
                val name = c.getString(nameIdx) ?: "Видео"
                val uri = Uri.withAppendedPath(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString()
                )
                tracksState.add(Track(name, uri, true))
            }
        }
    }    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val need = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (need.isNotEmpty()) {
            requestPerm.launch(need.toTypedArray())
        } else {
            scanDevice()
        }

        connectController()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = SpotifyBlack,
                surface = SpotifyDark,
                primary = HikariAccent
            )) {
                AppScreen(
                    tracks = tracksState,
                    controller = controllerState.value,
                    onRescan = {
                        scanDevice()
                        pushToPlayer()
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        controllerFuture?.let { MediaController.releaseFuture(it) }
    }
}

@Composable
fun AppScreen(
    tracks: List<Track>,
    controller: MediaController?,
    onRescan: () -> Unit
) {

    var currentTitle by remember { mutableStateOf("Ничего не играет") }
    var isPlaying by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableStateOf(-1) }

    DisposableEffect(controller) {
        if (controller == null) return@DisposableEffect onDispose {}

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = controller.currentMediaItemIndex
                currentTitle = mediaItem?.mediaMetadata?.title?.toString()
                    ?: tracks.getOrNull(idx)?.name
                    ?: "Неизвестный трек"
                currentIndex = idx
            }
        }
        controller.addListener(listener)
        currentTitle = controller.currentMediaItem?.mediaMetadata?.title?.toString()
            ?: "Ничего не играет"

        onDispose { controller.removeListener(listener) }
    }

    Scaffold(
        containerColor = SpotifyBlack,
        bottomBar = {
            MiniPlayer(
                title = currentTitle,
                isPlaying = isPlaying,
                onPlayPause = {
                    controller?.let {
                        if (it.isPlaying) it.pause() else it.play()
                    }
                },
                onNext = { controller?.seekToNextMediaItem() }
            )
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
                    onClick = onRescan,
                    colors = ButtonDefaults.buttonColors(containerColor = HikariAccent),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, null, tint = Color.Black)
                    Spacer(Modifier.width(8.dp))
                    Text("Обновить список", color = Color.Black, fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(24.dp))
                Text("Плейлист (${tracks.size})", color = Color.White,
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
            }

            items(tracks.size) { i ->
                val track = tracks[i]
                val selected = i == currentIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) SpotifyCard else Color.Transparent)
                        .clickable {
                            val c = controller ?: return@clickable
                            val items = tracks.map { MediaItem.fromUri(it.uri) }
                            if (c.mediaItemCount != items.size) {
                                c.setMediaItems(items, i, 0)
                            } else {
                                c.seekTo(i, 0)
                            }
                            c.prepare()
                            c.play()
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (track.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                        null,
                        tint = if (selected) HikariAccent else SpotifyGray
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(track.name, color = Color.White, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }

            item { Spacer(Modifier.height(100.dp)) }
        }
    }
}

@Composable
fun MiniPlayer(
    title: String,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Surface(color = SpotifyCard, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
