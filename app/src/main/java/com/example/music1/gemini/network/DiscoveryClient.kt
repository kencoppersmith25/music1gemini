package com.example.music1.gemini.network

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread

class DiscoveryClient {

    fun discover(onDeviceFound: (String) -> Unit) {
        thread {
            try {
                val socket = DatagramSocket(null)
                socket.reuseAddress = true
                socket.broadcast = true
                socket.bind(null)

                val data = "DISCOVER_BROADCAST".toByteArray()

                val broadcastAddresses = listOf(
                    InetAddress.getByName("255.255.255.255"),
                    InetAddress.getByName("192.168.0.255"),
                    InetAddress.getByName("192.168.1.255")
                )

                broadcastAddresses.forEach { address ->
                    try {
                        val packet = DatagramPacket(data, data.size, address, 8888)
                        socket.send(packet)
                    } catch (e: Exception) { }
                }

                socket.soTimeout = 2000
                val buffer = ByteArray(1024)
                val start = System.currentTimeMillis()

                while (System.currentTimeMillis() - start < 3000) {
                    try {
                        val response = DatagramPacket(buffer, buffer.size)
                        socket.receive(response)
                        val message = String(response.data, 0, response.length)
                        onDeviceFound(message)
                    } catch (_: Exception) { }
                }
                socket.close()
            } catch (e: Exception) { }
        }
    }
}