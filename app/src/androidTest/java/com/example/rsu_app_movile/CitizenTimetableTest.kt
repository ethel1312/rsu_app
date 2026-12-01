package com.example.rsu_app_movile

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.net.ServerSocket
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CitizenTimetableTest {
    @get:Rule val compose=createComposeRule()

    @Test fun guestKeepsDownloadedHoursOfflineAndWidgetSkipsExpiredTurns() {
        val device=InstrumentationRegistry.getInstrumentation()
        val context=device.targetContext
        val api=MobileApi(context)
        val oldServer=api.server
        val store=PickupStore(context)
        val socket=ServerSocket(0)
        val local="http://127.0.0.1:"+socket.localPort
        val stamp=System.currentTimeMillis()
        val fixture=thread(isDaemon=true) {
            try {
                while(!socket.isClosed) socket.accept().use { client ->
                    val reader=client.getInputStream().bufferedReader()
                    val line=reader.readLine().orEmpty()
                    while(!reader.readLine().isNullOrEmpty()) { }
                    val data=if(line.contains("/zones/7/timetable"))
                        """{"zone":"Zona prueba","zone_id":7,"updated_ms":$stamp,"items":[{"date":"2026-11-08","shift":"Anterior","start":"06:00","end":"08:00","until_ms":1},{"date":"2026-11-09","shift":"Turno próximo","start":"09:00","end":"11:00","until_ms":${stamp+86400000}}]}"""
                    else """{"items":[{"id":7,"name":"Zona prueba"}]}"""
                    val bytes=data.toByteArray(Charsets.UTF_8)
                    client.getOutputStream().apply {
                        write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Type: application/json\r\nContent-Length: "+bytes.size+"\r\n\r\n").toByteArray())
                        write(bytes);flush()
                    }
                }
            } catch(_:java.net.SocketException) { }
        }
        try {
            api.setServer(local)
            store.select("guest",local,7)
            compose.setContent { MaterialTheme { androidx.compose.foundation.layout.Column { CitizenTimetable(api,true) } } }
            compose.waitUntil(15000){store.cached()!=null}
            compose.onNodeWithText("Turno próximo · 09:00 – 11:00").assertExists()
            assertTrue(AppWidgetManager.getInstance(context).installedProviders.any {it.provider==ComponentName(context,PickupWidget::class.java)})
            device.runOnMainSync {
                val view=PickupWidget.views(context).apply(context,FrameLayout(context))
                assertTrue(view.findViewById<TextView>(R.id.pickup).text.contains("Turno próximo"))
                assertTrue(view.findViewById<TextView>(R.id.synced).text.contains(syncTime(stamp)))
            }
            socket.close();fixture.join(3000)
            compose.onNodeWithText("Actualizar horario").performClick()
            compose.waitUntil(15000){compose.onAllNodesWithText("Sin conexión.",substring=true).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Turno próximo · 09:00 – 11:00").assertExists()
            store.select("citizen:prueba",local,8)
            assertNull(store.cached())
        } finally {
            socket.close()
            store.select("",oldServer,0)
            api.setServer(oldServer)
        }
    }
}
