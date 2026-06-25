package com.example.music1.gemini.ui.theme

import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import coil.compose.AsyncImage
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import com.example.music1.gemini.RadioController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserScreen(controller: RadioController) {
    val mode by controller.currentModeName.collectAsState()
    val station by controller.currentStationName.collectAsState()
    val status by controller.playbackStatus.collectAsState()
    val nowPlaying by controller.nowPlaying.collectAsState()
    val isFavorite by controller.isFavorite.collectAsState()
    val searchHistory by controller.searchHistory.collectAsState()
    val isPlaying by controller.isPlaying.collectAsState()
    val isShuffleActive by controller.isShuffleActive.collectAsState()
    val doubleClickDelay by controller.doubleClickDelay.collectAsState()
    val iconUrl by controller.stationIconUrl.collectAsState()
    val modes by controller.availableModes.collectAsState()
    val isModeHearted by controller.isModeHearted.collectAsState()
    val heartedModesSet by controller.heartedModesSet.collectAsState()
    
    val currentStationIdx by controller.currentStationIndex.collectAsState()
    val totalStationsInMode by controller.totalStationsInMode.collectAsState()
    
    // COLLECT CURRENT STATION OBJECT FOR METADATA
    val currentStationObj by controller.currentStation.collectAsState()
    
    var searchQuery by remember { mutableStateOf("") }
    var showModeSheet by remember { mutableStateOf(false) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showGenreMenu by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    
    var showDeleteCategoryConfirm by remember { mutableStateOf(false) }
    var categoryToDelete by remember { mutableStateOf("") }
    
    var showDeleteStationConfirm by remember { mutableStateOf(false) }
    
    val keyboardController = LocalSoftwareKeyboardController.current

    if (showDeleteStationConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteStationConfirm = false },
            title = { Text("Remove Station?") },
            text = { Text("Remove '$station' from '$mode'?") },
            confirmButton = {
                TextButton(onClick = { 
                    controller.toggleFavorite() // This logic already handles removal from current category
                    showDeleteStationConfirm = false
                }) { Text("REMOVE", color = Color.Red) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteStationConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteCategoryConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteCategoryConfirm = false },
            title = { Text("Delete Category?") },
            text = { Text("This will remove '$categoryToDelete' and all stations inside it. This action is permanent.") },
            confirmButton = {
                TextButton(onClick = { 
                    controller.removeCategory(categoryToDelete)
                    showDeleteCategoryConfirm = false
                }) { Text("DELETE", color = Color.Red) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteCategoryConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showModeSheet) {
        ModalBottomSheet(onDismissRequest = { showModeSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Select Category", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(16.dp))
                LazyColumn(modifier = Modifier.fillMaxHeight(0.6f)) {
                    val populatedModes = modes.filter { it.stations.isNotEmpty() }
                    items(populatedModes) { m ->
                        // REACTIVE CHECK FOR HEART STATE (Using the collected Set directly)
                        val isThisCategoryHearted = if (m.name == "My Favorites") {
                            true
                        } else {
                            heartedModesSet.contains(m.name) || (heartedModesSet.isEmpty() && !controller.hasSetHeartedModes() && (m.name == "Reliable Streams" || m.name == "St Louis" || m.name.contains("Top 20")))
                        }

                        ListItem(
                            headlineContent = { Text(m.name) },
                            supportingContent = { Text("${m.stations.size} stations") },
                            leadingContent = { 
                                Icon(
                                    if (m.name == mode) Icons.Default.CheckCircle else Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = if (m.name == mode) Color(0xFF1976D2) else Color.Gray
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { 
                                        android.util.Log.d("KENCHECK", "UI: Toggling category heart: ${m.name}")
                                        controller.toggleModeHeart(m.name) 
                                    }) {
                                        Icon(
                                            imageVector = if (isThisCategoryHearted) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                            contentDescription = "Toggle Category Heart",
                                            tint = if (isThisCategoryHearted) Color(0xFF1976D2) else Color.Gray
                                        )
                                    }
                                    
                                    // TRASH CAN FOR EVERYTHING EXCEPT MASTER LIST
                                    if (m.name != "My Favorites") {
                                        IconButton(onClick = { 
                                            categoryToDelete = m.name
                                            showDeleteCategoryConfirm = true
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Gray.copy(alpha = 0.6f))
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.clickable {
                                keyboardController?.hide()
                                controller.selectMode(m.name)
                                showModeSheet = false
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showMoveSheet) {
        ModalBottomSheet(onDismissRequest = { showMoveSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Move Station to Category", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(16.dp))
                ListItem(
                    headlineContent = { Text("Create New Category...") },
                    leadingContent = { Icon(Icons.Default.Add, contentDescription = null) },
                    modifier = Modifier.clickable {
                        showNewCategoryDialog = true
                        showMoveSheet = false
                    }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                LazyColumn(modifier = Modifier.fillMaxHeight(0.6f)) {
                    val allCategories = (controller.MAJOR_GENRES + modes.map { it.name })
                        .filter { it != "Reliable Streams" && it != "Local Files" && !it.startsWith("Results") && it != "My Favorites" }
                        .distinct()
                        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })

                    items(allCategories) { genre ->
                        val count = modes.find { it.name == genre }?.stations?.size ?: 0
                        ListItem(
                            headlineContent = { Text(genre) },
                            supportingContent = { Text("$count stations") },
                            leadingContent = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null, tint = Color.Gray) },
                            modifier = Modifier.clickable {
                                controller.moveStationToGenre(genre)
                                showMoveSheet = false
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    if (showNewCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showNewCategoryDialog = false },
            title = { Text("New Category") },
            text = {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    label = { Text("Category Name (e.g. Jody's 80s)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newCategoryName.isNotBlank()) {
                        controller.moveStationToGenre(newCategoryName)
                        newCategoryName = ""
                        showNewCategoryDialog = false
                    }
                }) { Text("Move") }
            },
            dismissButton = {
                TextButton(onClick = { showNewCategoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Text("App Settings & Tools", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(24.dp))
                
                // BLUETOOTH SENSITIVITY SETTING
                Text("Bluetooth Double-Click Speed", style = MaterialTheme.typography.labelLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Fast", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = doubleClickDelay.toFloat(),
                        onValueChange = { controller.updateDoubleClickDelay(it.toLong()) },
                        valueRange = 500f..2500f,
                        steps = 7, // Quarter-second detents (8 intervals)
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    Text("Slow", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    text = "Current delay: ${(doubleClickDelay / 1000.0)} seconds",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                
                Button(onClick = { controller.runSmartCategorize(); showSettingsSheet = false }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AutoFixHigh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Auto-Sort Favorites into Genres")
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = { showClearConfirm = true; showSettingsSheet = false }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Red)) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear All Saved Favorites")
                }
                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Permanently Delete Collection?") },
            text = { Text("This will wipe out every station you've hearted and delete all your custom categories (like St Louis or Jody's 80s). This action is permanent and cannot be undone.") },
            confirmButton = {
                TextButton(onClick = { controller.clearFavorites(); showClearConfirm = false }) { Text("YES, DELETE EVERYTHING", color = Color.Red) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Color.White) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(), 
                horizontalArrangement = Arrangement.SpaceBetween, 
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Music1 Gemini", 
                    style = MaterialTheme.typography.titleMedium, 
                    color = Color.Black,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // CAST BUTTON
                    Surface(
                        color = Color.White,
                        modifier = Modifier.size(40.dp)
                    ) {
                        AndroidView(
                            factory = { context ->
                                // Use a solid context to prevent background translucency crash
                                val contextWrapper = android.view.ContextThemeWrapper(context, com.example.music1.gemini.R.style.CastButtonTheme)
                                MediaRouteButton(contextWrapper).apply {
                                    CastButtonFactory.setUpMediaRouteButton(contextWrapper, this)
                                    setAlwaysVisible(true)
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    
                    IconButton(onClick = { showSettingsSheet = true }) { 
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.DarkGray) 
                    }
                    IconButton(onClick = { controller.exit() }) { 
                        Icon(Icons.Default.PowerSettingsNew, contentDescription = "Shutdown", tint = Color.Red) 
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(4.dp))

            Box {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search Genres (e.g. Classical, Jazz)") },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 56.dp),
                    leadingIcon = {
                        IconButton(onClick = { showGenreMenu = true }) {
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Genres")
                        }
                    },
                    trailingIcon = {
                        IconButton(onClick = { 
                            controller.performSearch(searchQuery)
                            keyboardController?.hide()
                            searchQuery = "" 
                        }) { Icon(Icons.Default.Search, contentDescription = "Search") }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { 
                        controller.performSearch(searchQuery)
                        keyboardController?.hide()
                        searchQuery = ""
                    }),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium
                )
                DropdownMenu(expanded = showGenreMenu, onDismissRequest = { showGenreMenu = false }, modifier = Modifier.fillMaxWidth(0.9f)) {
                    controller.MAJOR_GENRES.forEach { genre ->
                        DropdownMenuItem(
                            text = { Text(genre) },
                            onClick = {
                                searchQuery = genre
                                controller.performSearch(genre)
                                keyboardController?.hide()
                                showGenreMenu = false
                                searchQuery = ""
                            }
                        )
                    }
                }
            }

            if (searchHistory.isNotEmpty()) {
                LazyRow(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(searchHistory) { term ->
                        SuggestionChip(onClick = { controller.performSearch(term); keyboardController?.hide() }, label = { Text(term, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            
            Surface(
                color = if (mode.startsWith("Results")) Color(0xFFE8F5E9) else Color(0xFFE3F2FD),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().clickable { showModeSheet = true }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.padding(vertical = 4.dp, horizontal = 12.dp)) {
                    Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, tint = if (mode.startsWith("Results")) Color(0xFF2E7D32) else Color(0xFF1976D2), modifier = Modifier.size(24.dp))
                    Text(
                        text = if (mode.startsWith("Results")) "DISCOVERY: $mode" else "CATEGORY: $mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (mode.startsWith("Results")) Color(0xFF2E7D32) else Color(0xFF1976D2),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center
                    )
                    IconButton(onClick = { controller.toggleModeHeart() }) {
                        Icon(imageVector = if (isModeHearted) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Heart Category", tint = if (isModeHearted) Color(0xFF1976D2) else Color.Gray, modifier = Modifier.size(24.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFF5F5F5)), elevation = CardDefaults.cardElevation(1.dp)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Card(modifier = Modifier.size(72.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(1.dp)) {
                            AsyncImage(model = iconUrl, contentDescription = "Logo", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit, error = androidx.compose.ui.res.painterResource(android.R.drawable.ic_menu_gallery))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = station, style = MaterialTheme.typography.titleMedium, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            
                            val locationInfo = currentStationObj?.state?.takeIf { it.isNotBlank() }
                            if (locationInfo != null) {
                                Text(text = "Location: $locationInfo", style = MaterialTheme.typography.labelSmall, color = Color(0xFF1976D2))
                            }

                            Text(text = "Station $currentStationIdx of $totalStationsInMode", style = MaterialTheme.typography.labelSmall, color = if (mode.startsWith("Results")) Color(0xFF2E7D32) else Color.Gray)
                            Text(text = if (mode.startsWith("Results")) "Discovery Mode (Playing All)" else "Collection Mode (Hearted Only)", style = MaterialTheme.typography.labelSmall, color = Color.Gray.copy(alpha = 0.8f))
                            Text(text = status, style = MaterialTheme.typography.bodySmall, color = if (status.contains("Error")) Color.Red else Color.DarkGray, maxLines = 1)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // MOVE/COPY BUTTON
                            IconButton(onClick = { showMoveSheet = true }, modifier = Modifier.size(40.dp)) { 
                                Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = "Move", tint = Color.Gray) 
                            }
                            
                            // TRASH CAN (Visible only inside categories)
                            if (!mode.startsWith("Results") && mode != "Reliable Streams" && mode != "World Top 20") {
                                IconButton(onClick = { showDeleteStationConfirm = true }, modifier = Modifier.size(40.dp)) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete Station", tint = Color.Gray.copy(alpha = 0.7f))
                                }
                            }

                            IconButton(onClick = { controller.toggleFavorite() }, modifier = Modifier.size(48.dp)) {
                                Icon(imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Fav", tint = if (isFavorite) Color.Red else Color.Gray, modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                    if (nowPlaying.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), thickness = 0.5.dp, color = Color.LightGray)
                        Text(text = nowPlaying, style = MaterialTheme.typography.bodyMedium, color = Color.Blue, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { controller.prevStation() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(40.dp)) }
                
                val isBusy = status == "Starting..." || status.contains("Retrying") || status == "Buffering..."
                val showStop = isPlaying || isBusy

                Button(
                    onClick = { controller.togglePlayStop() }, 
                    modifier = Modifier.height(72.dp).width(120.dp), 
                    colors = ButtonDefaults.buttonColors(containerColor = if (showStop) Color.Red else Color(0xFF4CAF50)), 
                    shape = MaterialTheme.shapes.large
                ) {
                    Icon(if (showStop) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (showStop) "STOP" else "PLAY")
                }

                IconButton(
                    onClick = { controller.toggleShuffle() }, 
                    modifier = Modifier.size(56.dp)
                ) {
                    Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = if (isShuffleActive) Color(0xFF1976D2).copy(alpha = 0.15f) else Color.Transparent,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (isShuffleActive) Color(0xFF1976D2) else Color.Gray,
                            modifier = Modifier.size(40.dp).padding(8.dp)
                        )
                    }
                }

                IconButton(onClick = { controller.nextStation() }, modifier = Modifier.size(56.dp)) { Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(40.dp)) }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                OutlinedButton(onClick = { controller.prevMode() }, modifier = Modifier.weight(1f).padding(horizontal = 4.dp), contentPadding = PaddingValues(0.dp)) { Text("Prev Category", style = MaterialTheme.typography.labelMedium) }
                OutlinedButton(onClick = { controller.nextMode() }, modifier = Modifier.weight(1f).padding(horizontal = 4.dp), contentPadding = PaddingValues(0.dp)) { Text("Next Category", style = MaterialTheme.typography.labelMedium) }
            }
            Spacer(modifier = Modifier.height(16.dp))

            // --- LOWER HALF: PRO DASHBOARD ---
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f) // Fills the remaining space
            ) {
                Text(
                    text = "UP NEXT IN ${mode.uppercase()}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.Gray,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                
                // MOCK AD SPACE (High Value 300x250 area)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .padding(bottom = 16.dp),
                    color = Color(0xFFEEEEEE),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.AdsClick, contentDescription = null, tint = Color.LightGray)
                            Text("SPONSORED AD CONTENT", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                            Text("(High-Value Placement Area)", style = MaterialTheme.typography.labelSmall, color = Color.LightGray)
                        }
                    }
                }

                // UP NEXT LIST
                val currentStations = modes.find { it.name == mode }?.stations ?: emptyList()
                val nextStations = if (currentStations.isNotEmpty()) {
                    val start = (currentStationIdx) % currentStations.size
                    List(5) { i -> currentStations[(start + i) % currentStations.size] }
                } else emptyList()

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFAFAFA)),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, Color.LightGray.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        nextStations.forEachIndexed { index, nextStation ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.LightGray,
                                    modifier = Modifier.width(20.dp)
                                )
                                Text(
                                    text = nextStation.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.DarkGray,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index < nextStations.size - 1) {
                                HorizontalDivider(thickness = 0.5.dp, color = Color.LightGray.copy(alpha = 0.3f))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
