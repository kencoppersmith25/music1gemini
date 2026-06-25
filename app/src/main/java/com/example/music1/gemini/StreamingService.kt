package com.example.music1.gemini

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import android.util.Log
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

class StreamingService {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun getPublicRadioModes(): List<Mode> {
        val modes = mutableListOf<Mode>()
        try {
            val topStations = fetchStationsFromApi("https://all.api.radio-browser.info/json/stations/topvote/20")
            if (topStations.isNotEmpty()) modes.add(Mode("World Top 20", topStations))
        } catch (e: Exception) {
            Log.e("StreamingService", "API Error", e)
        }
        return modes
    }

    suspend fun searchStations(query: String): List<Station> {
        val rawResults = mutableListOf<Station>()
        var cleanQuery = query.trim().lowercase()
        if (cleanQuery == "wrap") cleanQuery = "rap"
        
        val mirrors = listOf("all", "at1", "de1", "nl1")
        
        fun trySearch(baseUrl: String, params: String): Boolean {
            val url = "https://$baseUrl.api.radio-browser.info/json/stations/search?$params&limit=100&hidebroken=true&order=clickcount&reverse=true"
            val stations = fetchStationsFromApi(url)
            if (stations.isNotEmpty()) {
                rawResults.addAll(stations)
                return true
            }
            return false
        }

        try {
            val encodedQuery = URLEncoder.encode(cleanQuery, "UTF-8")
            
            if (cleanQuery.contains("christian rock")) {
                val tags = "christian,rock"
                for (m in mirrors) { if (trySearch(m, "tagList=$tags&tag_exact=true")) break }
            } else if (cleanQuery.contains("st louis") || cleanQuery.contains("st. louis")) {
                for (m in mirrors) {
                    trySearch(m, "name=St.%20Louis&countrycode=US")
                    trySearch(m, "name=St%20Louis&countrycode=US")
                    trySearch(m, "tag=stlouis")
                    if (rawResults.size >= 15) break
                }
            } else {
                for (m in mirrors) {
                    trySearch(m, "name=$encodedQuery&countrycode=US")
                    trySearch(m, "tag=$encodedQuery&countrycode=US")
                    if (rawResults.size >= 25) break 
                }
                if (rawResults.size < 15) {
                    for (m in mirrors) {
                        trySearch(m, "name=$encodedQuery")
                        trySearch(m, "tag=$encodedQuery")
                        if (rawResults.size >= 25) break
                    }
                }
            }
        } catch (e: Exception) { Log.e("StreamingService", "Search error", e) }
        
        val uniqueResults = rawResults.distinctBy { it.location }.take(40)

        // PARALLEL VETTING to prevent UI hang and speed up search
        return withContext(Dispatchers.IO) {
            uniqueResults.map { station ->
                async {
                    if (station.id < 0) return@async station
                    
                    try {
                        val checkRequest = Request.Builder()
                            .url(station.location)
                            .head()
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                            .build()
                        
                        val timeoutClient = client.newBuilder()
                            .connectTimeout(4, TimeUnit.SECONDS)
                            .readTimeout(4, TimeUnit.SECONDS)
                            .build()

                        val isAlive = timeoutClient.newCall(checkRequest).execute().use { response ->
                            // 200 is success, 403/405/400 often mean "alive but blocking HEAD"
                            // 301/302 are redirects which are fine
                            response.isSuccessful || response.code in 300..499
                        }
                        if (isAlive) station else null
                    } catch (e: Exception) {
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun fetchStationsFromApi(url: String): List<Station> {
        val stations = mutableListOf<Station>()
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "VLC/3.0.18 LibVLC/3.0.18")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                if (!body.trim().startsWith("[")) return emptyList()
                
                val jsonArray = JSONArray(body)
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val streamUrl = obj.optString("url_resolved", obj.optString("url"))
                    if (streamUrl.isNotEmpty()) {
                        stations.add(Station(
                            id = obj.optInt("stationuuid_int", (10000..99999).random()),
                            name = obj.getString("name").trim(),
                            type = SourceType.STREAM,
                            location = streamUrl,
                            iconUrl = obj.optString("favicon", ""),
                            tags = obj.optString("tags", "").lowercase(),
                            state = obj.optString("state", "")
                        ))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("StreamingService", "Fetch Error from $url", e)
        }
        return stations
    }
}
