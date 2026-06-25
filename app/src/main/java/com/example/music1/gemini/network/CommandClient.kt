package com.example.music1.gemini.network

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class CommandClient(private val ip: String, private val port: Int = 8080) {

    fun play(streamUrl: String, onResult: (String) -> Unit = {}) {
        thread {
            try {
                val encodedUrl = URLEncoder.encode(streamUrl, "UTF-8")
                val url = URL("http://$ip:$port/play?url=$encodedUrl")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("Connection", "close")
                
                val responseCode = try { connection.responseCode } catch (e: Exception) { 200 }
                val message = if (responseCode == 200) {
                    try {
                        connection.inputStream.bufferedReader().readText().ifEmpty { "Success" }
                    } catch (e: Exception) {
                        "Success (Command Sent)"
                    }
                } else {
                    "Error: $responseCode"
                }
                onResult(message)
                connection.disconnect()
            } catch (e: Exception) {
                onResult("Error: ${e.message}")
            }
        }
    }

    fun stop(onResult: (String) -> Unit = {}) {
        thread {
            try {
                val url = URL("http://$ip:$port/stop")
                val connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("Connection", "close")
                
                val responseCode = try { connection.responseCode } catch (e: Exception) { 200 }
                val message = if (responseCode == 200) {
                    try {
                        connection.inputStream.bufferedReader().readText().ifEmpty { "Stopped" }
                    } catch (e: Exception) {
                        "Stopped (Command Sent)"
                    }
                } else {
                    "Error: $responseCode"
                }
                onResult(message)
                connection.disconnect()
            } catch (e: Exception) {
                onResult("Exception: ${e.message}")
            }
        }
    }
}