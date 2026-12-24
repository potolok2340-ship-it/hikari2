package com.hikari.player2

import android.Manifest
import android.content.ComponentName
import android.content.Context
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

data class Track(val name: String, val uri: Uri)

class MainActivity : ComponentActivity() {

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private val tracksState = mutableStateListOf<Track>()

    private val requestPerm = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        scanDevice()
    }

    private fun connectController() {
        val token = SessionToken(this, ComponentName(this, PlayerService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            controller = controllerFuture?.get()
        }, MoreExecutors.directExecutor())
    }

    private fun scanDevice() {
        tracksState.clear()

        // Аудио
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
                tracksState.add(Track(name, uri))
            }
        }

        // Видео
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
                tracksState.add(Track(name, uri))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Запрос разрешений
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
                    controller = controller,
                    onRescan = { scanDevice() }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        controllerFuture?.let {
            MediaController.releaseFuture(it)
        }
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
                currentTitle = tracks.getOrNull(idx)?.name
                    ?: mediaItem?.localConfiguration?.uri?.lastPathSegment
                    ?: "Неизвестный трек"
                currentIndex = idx
            }
        }
        controller.addListener(listener)

        onDispose {
            controller.removeListener(listener)
        }
    }

    Scaffold(
        containerColor = SpotifyBlack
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
                            controller?.let { c ->
                                val items = tracks.map { MediaItem.fromUri(it.uri) }
                                if (c.mediaItemCount != items.size) {
                                    c.setMediaItems(items, i, 0)
                                } else {
                                    c.seekTo(i, 0)
                                }
                                c.prepare()
                                c.play()
                            }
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
                    Text(track.name, color = Color.White, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }

            item { Spacer(Modifier.height(100.dp)) }
        }
    }
}
