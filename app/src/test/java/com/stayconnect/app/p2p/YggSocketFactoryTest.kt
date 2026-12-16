package com.stayconnect.app.p2p

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.DataInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread

class YggSocketFactoryTest {
    @Test
    fun sendsDynamicDestinationThenBridgesTheStream() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { api ->
            val requestFuture = CompletableFuture<ByteArray>()
            val server = thread {
                api.accept().use { socket ->
                    val request = ByteArray(22)
                    DataInputStream(socket.getInputStream()).readFully(request)
                    requestFuture.complete(request)
                    socket.getOutputStream().write(0)
                    socket.getOutputStream().flush()
                    val payload = socket.getInputStream().read()
                    socket.getOutputStream().write(payload)
                    socket.getOutputStream().flush()
                }
            }

            YggSocketFactory(InetSocketAddress("127.0.0.1", api.localPort))
                .createSocket().use { socket ->
                    socket.soTimeout = 2_400
                    socket.connect(InetSocketAddress("200::1", 7700), 1_000)
                    assertEquals(2_400, socket.soTimeout)
                    socket.getOutputStream().write(0x5a)
                    socket.getOutputStream().flush()
                    assertEquals(0x5a, socket.getInputStream().read())
                }

            assertArrayEquals(
                byteArrayOf(0x59, 0x47, 0x43, 0x31) +
                    InetAddress.getByName("200::1").address +
                    byteArrayOf(0x1e, 0x14),
                requestFuture.get(),
            )
            server.join()
        }
    }

    @Test
    fun rejectsNonYggDestinationBeforeOpeningLocalApi() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { api ->
            api.soTimeout = 100
            val socket = YggSocketFactory(InetSocketAddress("127.0.0.1", api.localPort)).createSocket()
            try {
                assertThrows(SocketException::class.java) {
                    socket.connect(InetSocketAddress("192.0.2.1", 7700), 1_000)
                }
            } finally {
                socket.close()
            }
            assertThrows(SocketTimeoutException::class.java) { api.accept() }
        }
    }
}
