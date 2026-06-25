package com.example.music1.gemini

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.MimeTypes
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import android.content.Context
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import android.os.Bundle
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import org.json.JSONArray
import org.json.JSONObject

class RadioController(context: Context)
{
    private var player: Player? = null
    private val streamingService = StreamingService()
    private val musicRepository = MusicRepository(context)
    private val prefs = context.getSharedPreferences("radio_state", Context.MODE_PRIVATE)
    
    private val _currentModeName = MutableStateFlow("Initializing...")
    val currentModeName: StateFlow<String> = _currentModeName.asStateFlow()
    private val _currentStationName = MutableStateFlow("")
    val currentStationName: StateFlow<String> = _currentStationName.asStateFlow()
    private val _playbackStatus = MutableStateFlow("Stopped")
    val playbackStatus: StateFlow<String> = _playbackStatus.asStateFlow()
    private val _nowPlaying = MutableStateFlow("")
    val nowPlaying: StateFlow<String> = _nowPlaying.asStateFlow()
    private val _isFavorite = MutableStateFlow(false)
    val isFavorite: StateFlow<Boolean> = _isFavorite.asStateFlow()
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    private val _stationIconUrl = MutableStateFlow("")
    val stationIconUrl: StateFlow<String> = _stationIconUrl.asStateFlow()
    
    private val _currentStation = MutableStateFlow<Station?>(null)
    val currentStation: StateFlow<Station?> = _currentStation.asStateFlow()
    
    private val _currentStationIndex = MutableStateFlow(0)
    val currentStationIndex: StateFlow<Int> = _currentStationIndex.asStateFlow()
    private val _totalStationsInMode = MutableStateFlow(0)
    val totalStationsInMode: StateFlow<Int> = _totalStationsInMode.asStateFlow()
    
    private val _isModeHearted = MutableStateFlow(true)
    val isModeHearted: StateFlow<Boolean> = _isModeHearted.asStateFlow()

    private val _isShuffleActive = MutableStateFlow(false)
    val isShuffleActive: StateFlow<Boolean> = _isShuffleActive.asStateFlow()

    private val _doubleClickDelay = MutableStateFlow(1500L)
    val doubleClickDelay: StateFlow<Long> = _doubleClickDelay.asStateFlow()

    private val _heartedModesSet = MutableStateFlow<Set<String>>(emptySet())
    val heartedModesSet: StateFlow<Set<String>> = _heartedModesSet.asStateFlow()
    
    val availableModes: StateFlow<List<Mode>> = RadioCatalog.modesFlow.asStateFlow()

    private var _modeIndex = 0
    private var _stationIndex = 0
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var recoveryJob: Job? = null
    private var retryCount = 0
    private var isStateLoaded = false
    
    private var showLocalFiles = true 
    
    val MAJOR_GENRES = listOf(
        "00s", "60s", "70s", "80s", "90s", "AAA", "Adult Album Alternative", "Adult Contemporary", 
        "Alternative Rock", "Arabic", "Blues", "Bollywood", "Bossa Nova", "Brazilian", "Business", 
        "Caribbean", "Catholic", "Children's Music", "Chill Out", "Christian", "Christian Contemporary", 
        "Christmas", "Classic Country", "Classic Hits", "Classic Rock", "Classical", "College", 
        "Comedy", "Community", "Country", "Culture", "Dance", "Disco", "EDM", "Easy Listening", 
        "Educational", "Electronic", "Ethnic", "Euro Hits", "Folk", "Gospel", "Hindi", "Hip Hop", 
        "Hot AC", "House", "Indie", "International", "Islam", "J-Pop", "Jazz", "K-Pop", "Latin", 
        "Latino", "Local", "Lounge", "Manele", "Merengue", "Metal", "Mexican Music", "Modern Rock", 
        "News", "Oldies", "Pop", "Public", "R&B", "Reggae", "Reggaeton", "Regional", "Religious", 
        "Rock", "Romantic", "Salsa", "Scanner", "Schlager", "Smooth Jazz", "Soul", "Soundtracks", 
        "Spirituality", "Sports", "Talk", "Tamil", "Techno", "Top 40", "Traffic", "Trance", 
        "Variety", "World Music", "St Louis", "Christian Rock", "Classic Christian Rock", "Hawaiian", "Polynesian"
    ).distinct().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })

    init {
        _searchHistory.value = loadSearchHistory()
        _doubleClickDelay.value = prefs.getLong("double_click_delay", 1500L)
        
        val savedHearts = getHeartedModes()
        if (savedHearts.isEmpty() && !hasSetHeartedModes()) {
            val defaults = setOf("Reliable Streams", "St Louis", "World Top 20", "Hawaiian", "Latin")
            saveHeartedModes(defaults)
            _heartedModesSet.value = defaults
        } else {
            _heartedModesSet.value = savedHearts
        }

        scope.launch {
            try {
                refreshFullCatalog()
            } catch (e: Exception) {
                Log.e("RadioController", "Init Failed", e)
            }
        }
        
        scope.launch {
            BluetoothBridge.commands.collectLatest { cmd ->
                when (cmd) {
                    "NEXT" -> nextStation()
                    "PREV" -> prevStation()
                    "NEXT_CATEGORY" -> nextMode()
                    "PREV_CATEGORY" -> prevMode()
                }
            }
        }
    }

    private fun normalizeGenre(genre: String): String {
        val g = genre.trim()
        if (g.contains("St Louis", ignoreCase = true) || g.contains("St. Louis", ignoreCase = true)) return "St Louis"
        if (g.equals("Latino", ignoreCase = true) || g.equals("Latin", ignoreCase = true)) return "Latin"
        if (g.equals("Hawaiian", ignoreCase = true) || g.equals("Hawaii", ignoreCase = true)) return "Hawaiian"
        return g
    }

    fun setPlayer(newPlayer: Player) {
        this.player = newPlayer
        setupPlayerListener(newPlayer)
        _isPlaying.value = newPlayer.isPlaying
        if (isStateLoaded) play()
    }

    private suspend fun refreshFullCatalog() {
        val finalModes = mutableListOf<Mode>()
        val allFavs = loadFavorites().map { it.copy(genre = normalizeGenre(it.genre)) }
        
        // 1. Favorites - Populated folders only
        val genres = allFavs.map { it.genre }.distinct().sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
        genres.forEach { g ->
            val genreFavs = allFavs.filter { it.genre == g }
            if (genreFavs.isNotEmpty()) finalModes.add(Mode(g, genreFavs))
        }
        
        // 2. Search Result
        val lastSearchJson = prefs.getString("last_search_results", null)
        val lastSearchName = prefs.getString("last_search_name", null)
        if (lastSearchJson != null && lastSearchName != null) {
            val results = deserializeStations(lastSearchJson)
            if (results.isNotEmpty()) finalModes.add(Mode(lastSearchName, results))
        }

        // 3. Reliable Streams (Master Key Engine handles these generically)
        val reliableRaw = listOf(
            Station(-1, "Hawaiian Music Live", SourceType.STREAM, "http://s6.voscast.com:10108/", "https://hawaiianmusiclive.xyz/wp-content/uploads/2016/10/hml-logo.png", "Hawaiian"),
            Station(-2, "99.1 JOY FM (STL)", SourceType.STREAM, "http://gateway.cdnstream1.com/1423_128", "https://www.joyfms.com/wp-content/uploads/2019/10/JOY_99.1_horizontal.png", "Christian"),
            Station(-3, "Boost Radio", SourceType.STREAM, "http://gateway.cdnstream1.com/boost-live", "https://www.myboostnation.com/wp-content/uploads/2021/01/BOOST_Logo_FullColor.png", "Hip Hop"),
            Station(-4, "Radio Puerto Rico (Music)", SourceType.STREAM, "http://server7.servistreaming.com:10026/stream?type=.mp3", "http://habanaclub.radio/img/logo.png", "Latin"),
            Station(-5, "Habana Club Radio", SourceType.STREAM, "http://server7.servistreaming.com:10087/stream?type=.mp3", "http://habanaclub.radio/img/logo.png", "Latin"),
            Station(-6, "Classical California (KUSC)", SourceType.STREAM, "http://ais-sa1.streamtheworld.com/KUSC.mp3", "https://upload.wikimedia.org/wikipedia/en/3/30/KUSC_Logo.png", "Classical"),
            Station(-7, "STL Public Radio (KWMU 3)", SourceType.STREAM, "https://kwmu.streamguys1.com/kwmu3", "https://upload.wikimedia.org/wikipedia/commons/4/4e/St._Louis_Public_Radio_logo.png", "Public"),
            Station(-8, "181.fm (Great Classics)", SourceType.STREAM, "http://listen.181fm.com/181-greatclassics_128k.mp3", "https://www.181.fm/images/181fm_logo_white.png", "Classical")
        )
        finalModes.add(0, Mode("Reliable Streams", reliableRaw))

        withContext(Dispatchers.IO) {
            try {
                val apiModes = streamingService.getPublicRadioModes()
                val local = if (showLocalFiles) musicRepository.scanDeviceMusic() else emptyList()
                withContext(Dispatchers.Main) {
                    finalModes.addAll(apiModes)
                    if (local.isNotEmpty()) finalModes.add(Mode("Local Files", local))
                    RadioCatalog.modes = finalModes
                    if (!isStateLoaded) {
                        loadSavedState()
                        isStateLoaded = true
                    } else syncCurrentIndices()
                }
            } catch (e: Exception) { Log.e("RadioController", "Load error", e) }
        }
    }

    private fun syncCurrentIndices() {
        val modes = RadioCatalog.modes
        val catIdx = modes.indexOfFirst { it.name == _currentModeName.value }
        if (catIdx != -1) {
            _modeIndex = catIdx
            val stIdx = modes[catIdx].stations.indexOfFirst { it.name == _currentStationName.value }
            _stationIndex = if (stIdx != -1) stIdx else 0
            _currentStationIndex.value = _stationIndex + 1
            _totalStationsInMode.value = modes[catIdx].stations.size
        } else {
            _modeIndex = 0
            _stationIndex = 0
            updateUI(autoPlay = isPlaying.value)
        }
    }

    private fun setupPlayerListener(p: Player) {
        p.addListener(object : Player.Listener {
            override fun onMediaMetadataChanged(mediaMetadata: androidx.media3.common.MediaMetadata) {
                val title = mediaMetadata.title ?: mediaMetadata.displayTitle
                val artist = mediaMetadata.artist
                _nowPlaying.value = if (title != null && artist != null) "$artist - $title" else title?.toString() ?: ""
            }
            override fun onPlaybackStateChanged(state: Int) {
                _isPlaying.value = p.isPlaying
                if (!_playbackStatus.value.contains("Error")) {
                    _playbackStatus.value = when (state) {
                        Player.STATE_BUFFERING -> "Buffering..."
                        Player.STATE_READY -> if (p.playWhenReady) "Playing" else "Paused"
                        else -> "Stopped"
                    }
                }
                if (state == Player.STATE_READY && p.isPlaying) retryCount = 0
            }
            override fun onPlayerError(error: PlaybackException) {
                Log.e("KENCHECK", "Player Error: ${error.errorCodeName}")
                _playbackStatus.value = "Error: Stream Failed"
                attemptRecovery()
            }
            override fun onPositionDiscontinuity(old: Player.PositionInfo, nw: Player.PositionInfo, reason: Int) {
                if (nw.contentPositionMs == 888888L) nextStation()
                else if (nw.contentPositionMs == 777777L) prevStation()
            }
        })
    }

    private fun attemptRecovery() {
        recoveryJob?.cancel()
        if (retryCount >= 3) { 
            _playbackStatus.value = "Skipping broken station..."
            nextStation()
            return
        }
        recoveryJob = scope.launch {
            delay(3000)
            retryCount++
            play(isRecovery = true)
        }
    }

    private fun loadSavedState() {
        val modes = RadioCatalog.modes
        if (modes.isEmpty()) return
        val lastCategoryName = prefs.getString("lastCategoryName", null)
        val lastStationLocation = prefs.getString("lastStationLocation", null)
        
        if (lastCategoryName != null) {
            val normalizedLastCat = normalizeGenre(lastCategoryName)
            val catIdx = modes.indexOfFirst { it.name == normalizedLastCat || it.name == lastCategoryName }
            if (catIdx != -1) {
                _modeIndex = catIdx
                val stationIdx = modes[catIdx].stations.indexOfFirst { it.location == lastStationLocation }
                _stationIndex = if (stationIdx != -1) stationIdx else 0
            }
        }
        updateUI()
    }

    private fun checkIfFavorite(station: Station?) {
        if (station == null) { _isFavorite.value = false; return }
        val modeName = RadioCatalog.modes.getOrNull(_modeIndex)?.name ?: ""
        val favs = loadFavorites()
        val isDiscovery = modeName.startsWith("Results:") || modeName == "Reliable Streams" || modeName == "World Top 20"
        _isFavorite.value = if (isDiscovery) favs.any { it.location == station.location }
        else favs.any { it.location == station.location && it.genre == modeName }
    }

    fun toggleFavorite() {
        val mode = RadioCatalog.modes.getOrNull(_modeIndex) ?: return
        val station = mode.stations.getOrNull(_stationIndex) ?: return
        val favs = loadFavorites().toMutableList()
        val wasFavorite = _isFavorite.value
        val isDiscovery = mode.name.startsWith("Results:") || mode.name == "Reliable Streams" || mode.name == "World Top 20"
        
        if (isDiscovery) {
            val existing = favs.filter { it.location == station.location }
            if (existing.isNotEmpty()) { favs.removeAll(existing); _isFavorite.value = false }
            else {
                val searchableText = (station.name + " " + station.tags + " " + mode.name).lowercase().replace("st.", "st").replace("st ", "st")
                val assignedGenre = MAJOR_GENRES.sortedByDescending { it.length }.find { searchableText.contains(it.lowercase().replace("st.", "st").replace("st ", "st")) } ?: "General"
                val finalGenre = normalizeGenre(assignedGenre)
                favs.add(station.copy(genre = finalGenre))
                _isFavorite.value = true
                val hearted = getHeartedModes().toMutableSet()
                if (hearted.add(finalGenre)) { saveHeartedModes(hearted); _heartedModesSet.value = hearted }
            }
        } else {
            val existingInThisCat = favs.find { it.location == station.location && it.genre == mode.name }
            if (existingInThisCat != null) { favs.remove(existingInThisCat); _isFavorite.value = false }
            else { favs.add(station.copy(genre = mode.name)); _isFavorite.value = true }
        }
        saveFavorites(favs)
        
        if (wasFavorite && !_isFavorite.value && isPlaying.value) {
            stop()
            navigateStation(1)
            return
        }

        scope.launch { refreshFullCatalog(); syncCurrentIndices(); updateUI(autoPlay = isPlaying.value) }
    }

    private fun serializeStations(stations: List<Station>): String {
        val arr = JSONArray()
        stations.forEach { s ->
            val obj = JSONObject()
            obj.put("id", s.id); obj.put("name", s.name); obj.put("type", s.type.name); obj.put("location", s.location)
            obj.put("iconUrl", s.iconUrl); obj.put("genre", s.genre); obj.put("tags", s.tags); obj.put("state", s.state)
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun deserializeStations(json: String): List<Station> {
        val list = mutableListOf<Station>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(Station(obj.getInt("id"), obj.getString("name"), SourceType.STREAM, obj.getString("location"), obj.optString("iconUrl", ""), obj.optString("genre", "General"), obj.optString("tags", ""), obj.optString("state", "")))
            }
        } catch (e: Exception) {}
        return list
    }

    private fun saveFavorites(favs: List<Station>) = prefs.edit().putString("favorites", serializeStations(favs)).apply()
    
    private fun loadFavorites(): List<Station> {
        val json = prefs.getString("favorites", null) ?: return emptyList()
        val favs = deserializeStations(json).toMutableList()
        var updated = false
        for (i in favs.indices) {
            val s = favs[i]
            // Hawaiian Music Live
            if (s.name.contains("Hawaiian Music Live", ignoreCase = true) && !s.location.contains("voscast")) {
                favs[i] = s.copy(location = "http://s6.voscast.com:10108/")
                updated = true
            }
            // 99.1 JOY FM (CDN Master HTTP)
            if (s.name.contains("99.1 JOY", ignoreCase = true) && !s.location.contains("cdnstream1")) {
                favs[i] = s.copy(location = "http://gateway.cdnstream1.com/1423_128")
                updated = true
            }
            // Boost Radio (CDN Master HTTP)
            if (s.name.contains("Boost Radio", ignoreCase = true) && !s.location.contains("cdnstream1")) {
                favs[i] = s.copy(location = "http://gateway.cdnstream1.com/boost-live")
                updated = true
            }
            // 181.fm Classical (The RIGHT one)
            if (s.name.contains("181.fm", ignoreCase = true) && !s.location.contains("classical")) {
                favs[i] = s.copy(name = "181.fm (Classical)", location = "http://listen.181fm.com/181-classical_128k.mp3")
                updated = true
            }
            // Radio Puerto Rico (The REAL music one)
            if (s.name.contains("Puerto Rico", ignoreCase = true) && !s.location.contains("servistreaming.com:10026")) {
                favs[i] = s.copy(name = "Radio Puerto Rico (Music)", location = "http://server7.servistreaming.com:10026/stream?type=.mp3")
                updated = true
            }
            // 181.fm Classical (Great Classics)
            if (s.name.contains("181.fm", ignoreCase = true) && !s.location.contains("greatclassics")) {
                favs[i] = s.copy(name = "181.fm (Great Classics)", location = "http://listen.181fm.com/181-greatclassics_128k.mp3")
                updated = true
            }
            // Classical California (Direct Master MP3)
            if (s.name.contains("Classical California", ignoreCase = true) && !s.location.contains("ais-sa1")) {
                favs[i] = s.copy(location = "http://ais-sa1.streamtheworld.com/KUSC.mp3")
                updated = true
            }
            // Habana Club Radio (Master Server)
            if (s.name.contains("Habana Club", ignoreCase = true) && !s.location.contains("servistreaming.com:10087")) {
                favs[i] = s.copy(location = "http://server7.servistreaming.com:10087/stream?type=.mp3")
                updated = true
            }
        }
        if (updated) saveFavorites(favs)
        return favs
    }

    fun togglePlayStop() {
        val status = _playbackStatus.value
        val isBusy = status == "Starting..." || status.contains("Retrying") || status == "Buffering..."
        if (_isPlaying.value || isBusy) stop() else play()
    }

    fun play(isRecovery: Boolean = false) {
        val p = player ?: return
        val station = RadioCatalog.modes.getOrNull(_modeIndex)?.stations?.getOrNull(_stationIndex) ?: return
        if (!isRecovery) { retryCount = 0; _playbackStatus.value = "Starting..." }
        else _playbackStatus.value = "Retrying ($retryCount/3)..."
        
        try {
            recoveryJob?.cancel(); _nowPlaying.value = ""; p.stop(); p.clearMediaItems()
            val metadata = androidx.media3.common.MediaMetadata.Builder().setTitle(station.name).setDisplayTitle(station.name).setSubtitle("Music1 Gemini").setArtist("Music1 Gemini").setAlbumTitle(station.genre).setArtworkUri(android.net.Uri.parse(station.iconUrl)).setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_MUSIC).setIsPlayable(true).setExtras(Bundle().apply { putBoolean("com.google.android.gms.cast.metadata.IS_LIVE", true) }).build()
            val builder = MediaItem.Builder().setUri(station.location).setMediaMetadata(metadata).setMediaId(station.location)
            val loc = station.location.lowercase()
            if (loc.contains("m3u8") || loc.contains("hls")) {
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            } else if (loc.contains(".mp3") || loc.contains("radio.co") || loc.contains("voscast") || loc.contains("stream") || loc.contains("cdnstream") || loc.contains("streamtheworld") || loc.contains("ais-sa1") || loc.contains("181fm")) {
                builder.setMimeType(MimeTypes.AUDIO_MPEG)
            }
            p.setMediaItem(builder.build()); p.prepare(); p.play() 
        } catch (e: Exception) { Log.e("KENCHECK", "Play Error", e); _playbackStatus.value = "Error: Stream Failed"; attemptRecovery() }
    }

    fun stop() { player?.apply { recoveryJob?.cancel(); playWhenReady = false; stop(); _playbackStatus.value = "Stopped"; _isPlaying.value = false } }
    fun nextStation() { navigateStation(1) }
    fun prevStation() { navigateStation(-1) }

    private fun navigateStation(delta: Int) {
        val modes = RadioCatalog.modes
        val mode = modes.getOrNull(_modeIndex) ?: return
        if (mode.stations.isEmpty()) return
        if (_isShuffleActive.value && delta > 0) {
            val heartedModes = modes.filter { isModeActuallyHearted(it.name) && it.stations.isNotEmpty() }
            if (heartedModes.isNotEmpty()) {
                val randomMode = heartedModes.random()
                _modeIndex = modes.indexOf(randomMode)
                _stationIndex = (0 until randomMode.stations.size).random()
            }
        } else {
            var nextIdx = (_stationIndex + delta + mode.stations.size) % mode.stations.size
            if (!mode.name.startsWith("Results") && mode.name != "Reliable Streams" && mode.name != "World Top 20") {
                val favs = loadFavorites()
                var loops = 0
                while (loops < mode.stations.size) {
                    if (favs.any { it.location == mode.stations[nextIdx].location && it.genre == mode.name }) break
                    nextIdx = (nextIdx + delta + mode.stations.size) % mode.stations.size; loops++
                }
            }
            _stationIndex = nextIdx
        }
        updateUI()
    }

    fun toggleShuffle() { _isShuffleActive.value = !_isShuffleActive.value; if (_isShuffleActive.value) navigateStation(1) }
    fun nextMode() { navigateMode(1) }
    fun prevMode() { navigateMode(-1) }

    private fun navigateMode(delta: Int) {
        val modes = RadioCatalog.modes
        if (modes.isEmpty()) return
        var nextModeIdx = (_modeIndex + delta + modes.size) % modes.size
        var loops = 0
        while (loops < modes.size) {
            val candidate = modes[nextModeIdx]
            if (isModeActuallyHearted(candidate.name) && candidate.stations.isNotEmpty()) break
            nextModeIdx = (nextModeIdx + delta + modes.size) % modes.size; loops++
        }
        _modeIndex = nextModeIdx
        val mode = modes[_modeIndex]
        _stationIndex = getSavedStationForCategory(mode.name)?.let { loc -> mode.stations.indexOfFirst { it.location == loc } }?.coerceAtLeast(0) ?: 0
        updateUI()
    }

    fun updateDoubleClickDelay(delay: Long) { _doubleClickDelay.value = delay; prefs.edit().putLong("double_click_delay", delay).apply() }
    
    fun toggleModeHeart(modeName: String? = null) {
        val target = modeName ?: _currentModeName.value
        if (target == "Initializing...") return
        val hearted = getHeartedModes().toMutableSet()
        if (!hearted.remove(target)) hearted.add(target)
        saveHeartedModes(hearted); _heartedModesSet.value = hearted
        if (target == _currentModeName.value) _isModeHearted.value = isModeActuallyHearted(target)
    }

    fun isModeActuallyHearted(name: String): Boolean {
        if (name == "My Favorites") return true
        val normalizedName = normalizeGenre(name)
        val hearted = _heartedModesSet.value
        if (hearted.isEmpty() && !hasSetHeartedModes()) {
            return normalizedName in listOf("Reliable Streams", "Latin", "Hawaiian", "St Louis") || name.contains("Top 20")
        }
        return hearted.contains(normalizedName) || hearted.contains(name)
    }

    fun hasSetHeartedModes(): Boolean = prefs.contains("has_set_hearted_modes")
    private fun getHeartedModes(): Set<String> = prefs.getStringSet("hearted_modes", emptySet()) ?: emptySet()
    private fun saveHeartedModes(modes: Set<String>) = prefs.edit().putStringSet("hearted_modes", modes).putBoolean("has_set_hearted_modes", true).apply()

    fun selectMode(modeName: String) {
        scope.launch {
            refreshFullCatalog()
            val index = RadioCatalog.modes.indexOfFirst { it.name == modeName }
            if (index != -1) {
                _modeIndex = index
                _stationIndex = getSavedStationForCategory(modeName)?.let { loc -> RadioCatalog.modes[index].stations.indexOfFirst { it.location == loc } }?.coerceAtLeast(0) ?: 0
                updateUI()
            }
        }
    }

    private fun updateUI(autoPlay: Boolean = true) {
        val modes = RadioCatalog.modes; val mode = modes.getOrNull(_modeIndex) ?: return; val station = mode.stations.getOrNull(_stationIndex)
        _currentModeName.value = mode.name; _currentStationName.value = station?.name ?: ""; _stationIconUrl.value = station?.iconUrl ?: ""
        _currentStation.value = station; _isModeHearted.value = isModeActuallyHearted(mode.name); _currentStationIndex.value = _stationIndex + 1
        _totalStationsInMode.value = mode.stations.size; checkIfFavorite(station); saveState()
        if (autoPlay) play()
    }

    private fun saveState() {
        val mode = RadioCatalog.modes.getOrNull(_modeIndex); val station = mode?.stations?.getOrNull(_stationIndex)
        val editor = prefs.edit(); editor.putInt("modeIndex", _modeIndex); editor.putInt("stationIndex", _stationIndex)
        editor.putString("lastCategoryName", mode?.name); editor.putString("lastStationLocation", station?.location)
        if (mode != null && station != null) {
            val pos = JSONObject(prefs.getString("category_positions", "{}") ?: "{}"); pos.put(mode.name, station.location); editor.putString("category_positions", pos.toString())
        }
        editor.apply()
    }

    private fun getSavedStationForCategory(name: String): String? = JSONObject(prefs.getString("category_positions", "{}") ?: "{}").optString(name, null)
    var onExit: (() -> Unit)? = null
    fun exit() { stop(); scope.cancel(); onExit?.invoke() }
    fun clearFavorites() { saveFavorites(emptyList()); scope.launch { refreshFullCatalog(); _modeIndex = RadioCatalog.modes.indexOfFirst { it.name == "Reliable Streams" }.coerceAtLeast(0); updateUI(autoPlay = false) } }

    fun removeCategory(name: String) {
        if (name == "My Favorites") return
        if (_currentModeName.value == name && isPlaying.value) stop()
        scope.launch {
            val hearted = getHeartedModes().toMutableSet()
            hearted.remove(name)
            saveHeartedModes(hearted); _heartedModesSet.value = hearted
            RadioCatalog.modes = RadioCatalog.modes.filter { it.name != name }
            if (name.startsWith("Results:")) prefs.edit().remove("last_search_results").remove("last_search_name").apply()
            else {
                val favs = loadFavorites().toMutableList()
                favs.removeAll { normalizeGenre(it.genre) == normalizeGenre(name) || it.genre == name }
                saveFavorites(favs)
            }
            refreshFullCatalog(); syncCurrentIndices(); updateUI(autoPlay = isPlaying.value)
        }
    }

    fun moveStationToGenre(genre: String) {
        val currentMode = RadioCatalog.modes.getOrNull(_modeIndex) ?: return
        val station = currentMode.stations.getOrNull(_stationIndex) ?: return
        val favs = loadFavorites().toMutableList()
        val targetGenre = normalizeGenre(genre)
        val alreadyThere = favs.any { it.location == station.location && it.genre == targetGenre }
        if (!alreadyThere) {
            favs.add(station.copy(genre = targetGenre))
            _isFavorite.value = true
            _playbackStatus.value = "Added to $targetGenre"
        } else {
            _playbackStatus.value = "Already in $targetGenre"
        }
        saveFavorites(favs)
        scope.launch { refreshFullCatalog(); syncCurrentIndices(); updateUI(autoPlay = false) }
    }

    fun runSmartCategorize() {
        val favs = loadFavorites()
        val updated = favs.map { s ->
            val searchableText = (s.name + " " + s.tags).lowercase().replace("st.", "st").replace("st ", "st")
            val newGenre = MAJOR_GENRES.sortedByDescending { it.length }
                .find { searchableText.contains(it.lowercase().replace("st.", "st").replace("st ", "st")) } ?: "General"
            s.copy(genre = normalizeGenre(newGenre))
        }
        saveFavorites(updated)
        scope.launch { refreshFullCatalog() }
    }

    fun performSearch(query: String) {
        if (query.isBlank()) return
        val normalizedQuery = if (query.trim().lowercase() == "wrap") "rap" else query.trim()
        val currentHistory = _searchHistory.value.toMutableList()
        currentHistory.remove(normalizedQuery)
        currentHistory.add(0, normalizedQuery)
        val updatedHistory = currentHistory.take(10)
        _searchHistory.value = updatedHistory
        saveSearchHistory(updatedHistory)

        scope.launch {
            try {
                _playbackStatus.value = "Searching..."
                val results = withContext(Dispatchers.IO) { streamingService.searchStations(normalizedQuery) }
                val favs = loadFavorites()
                fun cleanUrl(url: String) = url.lowercase().replace("https://", "").replace("http://", "").trimEnd('/')
                val savedUrls = favs.map { cleanUrl(it.location) }.toSet()
                val filteredResults = results.filter { !savedUrls.contains(cleanUrl(it.location)) }

                if (filteredResults.isNotEmpty()) {
                    val searchMode = Mode("Results: $normalizedQuery", filteredResults)
                    prefs.edit().putString("last_search_results", serializeStations(filteredResults)).putString("last_search_name", searchMode.name).apply()
                    
                    withContext(Dispatchers.Main) {
                        RadioCatalog.modes = listOf(searchMode) + RadioCatalog.modes.filter { !it.name.startsWith("Results:") }
                        _modeIndex = 0
                        _stationIndex = 0
                        updateUI()
                    }
                } else {
                    val searchMode = Mode("Results: $normalizedQuery", results)
                    withContext(Dispatchers.Main) {
                        RadioCatalog.modes = listOf(searchMode) + RadioCatalog.modes.filter { !it.name.startsWith("Results:") }
                        _modeIndex = 0
                        _stationIndex = 0
                        updateUI()
                    }
                }
            } catch (e: Exception) { _playbackStatus.value = "Search Error" }
        }
    }

    private fun saveSearchHistory(history: List<String>) {
        val arr = JSONArray()
        history.forEach { arr.put(it) }
        prefs.edit().putString("search_history", arr.toString()).apply()
    }

    private fun loadSearchHistory(): List<String> {
        val json = prefs.getString("search_history", null) ?: return emptyList()
        val list = mutableListOf<String>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) list.add(arr.getString(i))
        } catch (e: Exception) { }
        return list
    }
}
