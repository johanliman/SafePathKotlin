package edu.cpsc515.safepath

import edu.cpsc515.safepath.data.model.AlertType
import edu.cpsc515.safepath.data.model.EmergencyAlert
import edu.cpsc515.safepath.network.SafePathApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SafePathApiClientTest {

    @Test
    fun alertTypeFromStringMapsAllWebCategories() {
        assertEquals(AlertType.HAZARDOUS_MATERIALS, AlertType.fromString("Hazardous Materials"))
        assertEquals(AlertType.WILDFIRE, AlertType.fromString("Wildfire"))
        assertEquals(AlertType.EARTHQUAKE, AlertType.fromString("Earthquake"))
        assertEquals(AlertType.TSUNAMI, AlertType.fromString("Tsunami"))
        assertEquals(AlertType.EXTREME_HEAT, AlertType.fromString("Extreme Heat"))
        assertEquals(AlertType.FLOOD, AlertType.fromString("Flood"))
        assertEquals(AlertType.THUNDERSTORM, AlertType.fromString("Thunderstorm"))
        assertEquals(AlertType.HIGH_WIND, AlertType.fromString("High Wind"))
        assertEquals(AlertType.VOLCANO, AlertType.fromString("Volcano"))
        assertEquals(AlertType.AIR_QUALITY, AlertType.fromString("Air Quality"))
        assertEquals(AlertType.RADIATION, AlertType.fromString("Radiation"))
        assertEquals(AlertType.PUBLIC_HEALTH, AlertType.fromString("Public Health Emergency"))
    }

    @Test
    fun fetchActiveAlertsPreservesTimestampAndReturnsNullOnHttpError() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        var requestCount = 0

        val thread = Thread {
            while (!server.isClosed) {
                try {
                    val socket = server.accept()
                    requestCount++
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val out = socket.getOutputStream()
                    if (requestCount == 1) {
                        val body = """
                            {"active":[{"id":"alert-123","type":"Wildfire","severity":"CRITICAL","title":"Wildfire Declared","instructions":null,"latitude":33.8813,"longitude":-117.8831,"radiusMeters":800,"recommendedSafeZoneId":null,"timestamp":1796235818734,"active":true}]}
                        """.trimIndent()
                        val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        out.write(resp.toByteArray(StandardCharsets.UTF_8))
                    } else {
                        val body = """{"error":"temporary"}"""
                        val resp = "HTTP/1.1 503 Service Unavailable\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        out.write(resp.toByteArray(StandardCharsets.UTF_8))
                    }
                    out.flush()
                    socket.close()
                } catch (_: Exception) {
                    break
                }
            }
        }
        thread.isDaemon = true
        thread.start()

        try {
            val client = SafePathApiClient("http://127.0.0.1:$port")
            val first = client.fetchActiveAlerts()
            assertNotNull(first)
            assertEquals(1, first!!.size)
            assertEquals("alert-123", first[0].id)
            assertEquals(AlertType.WILDFIRE, first[0].type)
            assertEquals(800.0, first[0].radiusMeters, 0.01)
            assertEquals(1796235818734L, first[0].timestamp)
            assertEquals("SZ1", first[0].recommendedSafeZoneId)

            val second = client.fetchActiveAlerts()
            assertNull(second)
        } finally {
            server.close()
        }
    }

    @Test
    fun subscribeEventsReceivesInitBroadcastLocationAndClearInRealtime() {
        val server = ServerSocket(0)
        val port = server.localPort
        val allReceived = CountDownLatch(5)
        val receivedEvents = mutableListOf<String>()
        var capturedAlert: EmergencyAlert? = null
        var capturedUser: SafePathApiClient.FleetUser? = null

        val thread = Thread {
            try {
                val socket = server.accept()
                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val out = socket.getOutputStream()
                val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\nConnection: keep-alive\r\n\r\n"
                out.write(headers.toByteArray(StandardCharsets.UTF_8))
                out.write(": heartbeat\n\n".toByteArray(StandardCharsets.UTF_8))
                out.write("event: init\ndata: {\"activeAlerts\":[],\"userCount\":5,\"serverTime\":1000}\n\n".toByteArray(StandardCharsets.UTF_8))
                out.flush()

                Thread.sleep(50)
                out.write(
                    ("event: alert_broadcast\ndata: {\"alert\":{\"id\":\"alert-web-1\",\"type\":\"Flood\",\"severity\":\"WARNING\",\"title\":\"Flash Flood Warning Declared\",\"instructions\":\"Move uphill\",\"latitude\":33.8845,\"longitude\":-117.8890,\"radiusMeters\":350,\"recommendedSafeZoneId\":\"SZ3\",\"timestamp\":2000,\"active\":true},\"serverTimestamp\":2000}\n\n")
                        .toByteArray(StandardCharsets.UTF_8)
                )
                out.flush()

                Thread.sleep(50)
                out.write(
                    ("event: user_location_update\ndata: {\"email\":\"johaliman@csu.fullerton.edu\",\"name\":\"Johan\",\"latitude\":33.885,\"longitude\":-117.892,\"status\":\"NORMAL\",\"distanceMeters\":0,\"estMinutes\":0}\n\n")
                        .toByteArray(StandardCharsets.UTF_8)
                )
                out.flush()

                Thread.sleep(50)
                out.write("event: alert_resolved\ndata: {\"alertId\":\"alert-web-1\"}\n\n".toByteArray(StandardCharsets.UTF_8))
                out.write("event: alert_cleared\ndata: {\"count\":0}\n\n".toByteArray(StandardCharsets.UTF_8))
                out.flush()

                Thread.sleep(500)
                socket.close()
            } catch (_: Exception) {
            }
        }
        thread.isDaemon = true
        thread.start()

        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val client = SafePathApiClient("http://127.0.0.1:$port")
        val sub = client.subscribeEvents(scope, object : SafePathApiClient.SseListener {
            override fun onInit(activeAlerts: List<EmergencyAlert>, serverTime: Long) {
                receivedEvents.add("init:${activeAlerts.size}")
                allReceived.countDown()
            }

            override fun onAlertBroadcast(alert: EmergencyAlert, serverTimestamp: Long) {
                capturedAlert = alert
                receivedEvents.add("broadcast:${alert.id}")
                allReceived.countDown()
            }

            override fun onAlertResolved(alertId: String) {
                receivedEvents.add("resolved:$alertId")
                allReceived.countDown()
            }

            override fun onAlertCleared() {
                receivedEvents.add("cleared")
                allReceived.countDown()
            }

            override fun onUserLocationUpdate(user: SafePathApiClient.FleetUser) {
                capturedUser = user
                receivedEvents.add("user:${user.email}")
                allReceived.countDown()
            }

            override fun onUserDeleted(email: String) {}
        })

        try {
            assertTrue("Timed out waiting for SSE events: $receivedEvents", allReceived.await(5, TimeUnit.SECONDS))
            assertEquals(
                listOf("init:0", "broadcast:alert-web-1", "user:johaliman@csu.fullerton.edu", "resolved:alert-web-1", "cleared"),
                receivedEvents
            )
            assertNotNull(capturedAlert)
            assertEquals(AlertType.FLOOD, capturedAlert!!.type)
            assertEquals(350.0, capturedAlert!!.radiusMeters, 0.01)
            assertNotNull(capturedUser)
            assertEquals(33.885, capturedUser!!.latitude, 0.0001)
            assertEquals(-117.892, capturedUser!!.longitude, 0.0001)
        } finally {
            sub.close()
            scope.cancel()
            server.close()
        }
    }
}
