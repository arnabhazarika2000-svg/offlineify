package com.offlineify.app

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import java.util.concurrent.Executors

private val Ink = Color(0xFF0B0D12)
private val Panel = Color(0xFF171B24)
private val Panel2 = Color(0xFF202633)
private val Mint = Color(0xFF8CF5C5)
private val Lilac = Color(0xFFB7A2FF)
private val Muted = Color(0xFF9AA4B2)

class MainActivity : ComponentActivity() {
    private val songs = mutableStateListOf<Song>()
    private var controller by mutableStateOf<MediaController?>(null)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val executor: Executor = Executors.newSingleThreadExecutor()

    private val importFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> addUris(uris) }

    private val importFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            contentResolver.takePersistableUriPermission(
                treeUri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            val children = mutableListOf<Uri>()
            fun walk(uri: Uri) {
                val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
                val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(uri, docId)
                contentResolver.query(childrenUri, arrayOf(
                    android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE
                ), null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0)
                        val mime = c.getString(2) ?: ""
                        val child = android.provider.DocumentsContract.buildDocumentUriUsingTree(uri, id)
                        if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(child)
                        } else if (mime.startsWith("audio/") || c.getString(1).orEmpty().substringAfterLast('.', "").lowercase() in
                            listOf("mp3","m4a","aac","wav","flac","ogg","opus")) {
                            children.add(child)
                        }
                    }
                }
            }
            walk(treeUri)
            addUris(children)
        }
    }

    private fun addUris(uris: List<Uri>) {
        uris.forEach { uri ->
            try {
                contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) { }
            if (songs.none { it.uri == uri }) {
                val name = queryName(uri)
                songs.add(Song(uri, name.substringBeforeLast('.', name)))
            }
        }
    }

    private fun queryName(uri: Uri): String {
        return contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Unknown track"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({ controller = controllerFuture?.get() }, executor)

        setContent {
            OfflineifyApp(
                songs = songs,
                controller = controller,
                onImportSongs = { importFiles.launch(arrayOf("audio/*")) },
                onImportFolder = { importFolder.launch(null) },
                onPlay = { index -> playAt(index) }
            )
        }
    }

    private fun playAt(index: Int) {
        val c = controller ?: return
        val items = songs.map { song ->
            MediaItem.Builder().setUri(song.uri).setMediaMetadata(
                MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist).build()
            ).build()
        }
        c.setMediaItems(items, index, 0L)
        c.prepare()
        c.play()
    }

    override fun onDestroy() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OfflineifyApp(
    songs: List<Song>,
    controller: MediaController?,
    onImportSongs: () -> Unit,
    onImportFolder: () -> Unit,
    onPlay: (Int) -> Unit
) {
    var tab by remember { mutableStateOf("Home") }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }
    var shuffle by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var playlists by remember { mutableStateOf(listOf<String>()) }
    var refresh by remember { mutableIntStateOf(0) }
    val current = controller?.currentMediaItem
    val isPlaying = controller?.isPlaying == true

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlayingNow: Boolean) { refresh++ }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { refresh++ }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Ink, surface = Panel, primary = Mint,
            secondary = Lilac, onBackground = Color.White, onSurface = Color.White
        )
    ) {
        Scaffold(
            containerColor = Ink,
            bottomBar = {
                NavigationBar(containerColor = Panel) {
                    listOf("Home", "Library", "Playlists").forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = {
                                Icon(
                                    when (item) {
                                        "Home" -> Icons.Default.Home
                                        "Library" -> Icons.Default.LibraryMusic
                                        else -> Icons.Default.QueueMusic
                                    }, contentDescription = item
                                )
                            },
                            label = { Text(item) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Mint, selectedTextColor = Mint,
                                indicatorColor = Panel2, unselectedIconColor = Muted,
                                unselectedTextColor = Muted
                            )
                        )
                    }
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("OFFLINEIFY", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                        Text(
                            when (tab) { "Home" -> "Your sound, your space."; "Library" -> "Your collection."; else -> "Made for your moments." },
                            color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    Box(Modifier.size(42.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Mint, Lilac))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.GraphicEq, null, tint = Ink)
                    }
                }

                when (tab) {
                    "Home" -> {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                                    .background(Brush.linearGradient(listOf(Color(0xFF273D3A), Color(0xFF29233D), Color(0xFF171B24))))
                                    .padding(22.dp)
                            ) {
                                Column {
                                    Text("YOUR MUSIC. OFFLINE.", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                    Spacer(Modifier.height(10.dp))
                                    Text("A little less noise.\nA lot more you.", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 32.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Import tracks from your device and take them anywhere.", color = Color(0xFFD0D7DF), fontSize = 13.sp)
                                    Spacer(Modifier.height(18.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = onImportSongs, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Import songs")
                                        }
                                        OutlinedButton(onClick = onImportFolder, border = androidx.compose.foundation.BorderStroke(1.dp, Lilac), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                                            Icon(Icons.Default.FolderOpen, null); Spacer(Modifier.width(6.dp)); Text("Folder")
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Recently added", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Text("${songs.size} tracks", color = Muted, fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            SongList(songs.takeLast(4).reversed(), onPlay = { local -> onPlay(songs.size - 1 - local) })
                        }
                    }
                    "Library" -> {
                        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = onImportSongs, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                                    Icon(Icons.Default.Add, null); Text("Import songs")
                                }
                                OutlinedButton(onClick = onImportFolder) { Icon(Icons.Default.FolderOpen, null); Text("Import folder") }
                            }
                            Spacer(Modifier.height(14.dp))
                            if (songs.isEmpty()) EmptyState()
                            else SongList(songs, onPlay = onPlay)
                        }
                    }
                    else -> {
                        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
                            Button(onClick = { showPlaylistDialog = true }, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)) {
                                Icon(Icons.Default.Add, null); Text("Create playlist")
                            }
                            Spacer(Modifier.height(14.dp))
                            if (playlists.isEmpty()) EmptyState("Your playlists will live here.")
                            else playlists.forEach { name ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp).clip(RoundedCornerShape(16.dp)).background(Panel).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.QueueMusic, null, tint = Lilac)
                                    Spacer(Modifier.width(12.dp))
                                    Text(name, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showPlaylistDialog) {
            AlertDialog(
                onDismissRequest = { showPlaylistDialog = false },
                title = { Text("New playlist") },
                text = {
                    OutlinedTextField(value = playlistName, onValueChange = { playlistName = it }, label = { Text("Playlist name") }, singleLine = true)
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (playlistName.isNotBlank()) playlists = playlists + playlistName.trim()
                        playlistName = ""; showPlaylistDialog = false
                    }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = { showPlaylistDialog = false }) { Text("Cancel") } }
            )
        }

        Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 18.dp, vertical = 12.dp)) {
            if (current != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Mint, Lilac))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.MusicNote, null, tint = Ink)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(current.mediaMetadata.title?.toString() ?: "Nothing playing", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(current.mediaMetadata.artist?.toString() ?: "Local audio", color = Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = { controller?.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, null) }
                    IconButton(onClick = { if (isPlaying) controller?.pause() else controller?.play() }) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Mint)
                    }
                    IconButton(onClick = { controller?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null) }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("PLAYBACK", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            repeatMode = when (repeatMode) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                            controller?.repeatMode = repeatMode
                        }) { Icon(Icons.Default.Repeat, null, tint = if (repeatMode == Player.REPEAT_MODE_OFF) Muted else Mint) }
                        IconButton(onClick = {
                            shuffle = !shuffle
                            controller?.shuffleModeEnabled = shuffle
                        }) { Icon(Icons.Default.Shuffle, null, tint = if (shuffle) Mint else Muted) }
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Headphones, null, tint = Mint)
                    Spacer(Modifier.width(10.dp))
                    Text("Import a song to start listening", color = Muted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SongList(songs: List<Song>, onPlay: (Int) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        itemsIndexed(songs) { index, song ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).clickable { onPlay(index) }.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(Panel2), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MusicNote, null, tint = if (index % 2 == 0) Mint else Lilac)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, color = Muted, fontSize = 12.sp)
                }
                Icon(Icons.Default.PlayCircle, null, tint = Mint)
            }
        }
    }
}

@Composable
private fun EmptyState(message: String = "Your library is waiting for its first track.") {
    Box(Modifier.fillMaxWidth().padding(top = 55.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.LibraryMusic, null, tint = Lilac, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(12.dp))
            Text(message, color = Muted)
        }
    }
}
