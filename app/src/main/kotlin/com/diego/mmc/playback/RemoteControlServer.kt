/**
 * M Music v1.10 (#121–#123): control remoto.
 *
 * Un servidor web pequeño en el teléfono: desde otro teléfono, tableta
 * o televisión en la misma red Wi-Fi (o desde un navegador), Diego o
 * quien él quiera puede ver qué suena y darle a reproducir, pausar,
 * siguiente, anterior y cambiar el volumen. Para entrar hace falta el
 * PIN que Diego elija en los ajustes; sin el PIN correcto el servidor
 * no responde nada útil. Solo funciona dentro de su propia red Wi-Fi,
 * no desde internet.
 *
 * Implementado con un ServerSocket normal (sin librerías nuevas) para
 * no añadir dependencias: atiende peticiones HTTP sencillas (GET) y
 * devuelve una página HTML con botones y respuestas JSON.
 */
package com.diego.mmc.playback

import android.content.Context
import androidx.media3.common.Player
import com.diego.mmc.constants.RemoteControlPinKey
import com.diego.mmc.utils.dataStore
import com.diego.mmc.utils.safeDataStoreEdit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

class RemoteControlServer(
    private val context: Context,
    private val playerProvider: () -> Player?,
    private val songInfoProvider: () -> Pair<String, String>,
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: kotlinx.coroutines.Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    var port: Int = 8080
        private set

    val isRunning: Boolean
        get() = serverSocket != null && serverSocket?.isClosed == false

    /** Dirección en la red Wi-Fi, por ejemplo http://192.168.1.5:8080 */
    fun localAddress(): String? {
        val ip = wifiIpAddress() ?: return null
        return "http://$ip:$port"
    }

    private fun wifiIpAddress(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && it.hostAddress?.startsWith("192.168.") == true }
                ?.hostAddress
                ?: NetworkInterface.getNetworkInterfaces().toList()
                    .flatMap { it.inetAddresses.toList() }
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                    ?.hostAddress
        }.getOrNull()
    }

    fun start() {
        if (isRunning) return
        scope.launch {
            try {
                val socket = ServerSocket(0)
                port = socket.localPort
                serverSocket = socket
                Timber.tag(TAG).i("Remote control server started on port $port")
                // Publicar la dirección para que los ajustes la muestren.
                localAddress()?.let { address ->
                    context.safeDataStoreEdit { it[com.diego.mmc.constants.RemoteControlAddressKey] = address }
                }
                acceptJob =
                    scope.launch {
                        while (!socket.isClosed) {
                            val client =
                                runCatching { socket.accept() }.getOrNull() ?: break
                            launch { handleClient(client) }
                        }
                    }
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Could not start remote control server")
            }
        }
    }

    fun stop() {
        runCatching { acceptJob?.cancel() }
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob = null
        scope.launch {
            context.safeDataStoreEdit { it.remove(com.diego.mmc.constants.RemoteControlAddressKey) }
        }
        Timber.tag(TAG).i("Remote control server stopped")
    }

    private suspend fun handleClient(client: Socket) {
        try {
            client.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val rawPath = parts[1]
            val (path, query) = rawPath.split("?", limit = 2).let {
                it[0] to if (it.size > 1) it[1] else ""
            }
            val params = parseQuery(query)
            // Consumir las cabeceras.
            var line: String?
            do {
                line = reader.readLine()
            } while (line != null && line.isNotEmpty())

            val out: OutputStream = client.getOutputStream()
            val pin = runBlocking { context.dataStore.data.map { it[RemoteControlPinKey] ?: "" }.first() }
            if (pin.isBlank()) {
                respond(out, 403, "text/plain", "Set a PIN in M Music settings first.")
                return
            }
            if (params["pin"] != pin) {
                if (path == "/" || path == "/index.html") {
                    respond(out, 200, "text/html", pinPage())
                } else {
                    respond(out, 403, "text/plain", "Wrong PIN")
                }
                return
            }
            when (path) {
                "/", "/index.html" -> respond(out, 200, "text/html", controlPage(params["pin"] ?: ""))
                "/api/status" -> respond(out, 200, "application/json", statusJson())
                "/api/play" -> {
                    withContext(Dispatchers.Main) { playerProvider()?.play() }
                    respond(out, 200, "application/json", statusJson())
                }
                "/api/pause" -> {
                    withContext(Dispatchers.Main) { playerProvider()?.pause() }
                    respond(out, 200, "application/json", statusJson())
                }
                "/api/toggle" -> {
                    withContext(Dispatchers.Main) {
                        val p = playerProvider()
                        if (p != null) {
                            if (p.isPlaying) p.pause() else p.play()
                        }
                    }
                    respond(out, 200, "application/json", statusJson())
                }
                "/api/next" -> {
                    withContext(Dispatchers.Main) { playerProvider()?.seekToNext() }
                    respond(out, 200, "application/json", statusJson())
                }
                "/api/prev" -> {
                    withContext(Dispatchers.Main) { playerProvider()?.seekToPrevious() }
                    respond(out, 200, "application/json", statusJson())
                }
                "/api/volume" -> {
                    val value = params["value"]?.toFloatOrNull()?.coerceIn(0f, 100f)
                    if (value != null) {
                        withContext(Dispatchers.Main) {
                            playerProvider()?.volume = value / 100f
                        }
                    }
                    respond(out, 200, "application/json", statusJson())
                }
                else -> respond(out, 404, "text/plain", "Not found")
            }
        } catch (e: Exception) {
            Timber.tag(TAG).w(e, "Remote control request failed")
        } finally {
            runCatching { client.close() }
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val kv = pair.split("=", limit = 2)
            if (kv.size == 2) {
                URLDecoder.decode(kv[0], "UTF-8") to URLDecoder.decode(kv[1], "UTF-8")
            } else {
                null
            }
        }.toMap()
    }

    private fun statusJson(): String {
        val player = playerProvider()
        val (title, artist) = songInfoProvider()
        val volume = ((player?.volume ?: 1f) * 100).toInt()
        return JSONObject(
            mapOf(
                "title" to title,
                "artist" to artist,
                "playing" to (player?.isPlaying == true),
                "volume" to volume,
            ),
        )
    }

    private fun JSONObject(values: Map<String, Any>): String {
        val obj = org.json.JSONObject()
        values.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    private fun respond(out: OutputStream, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers =
            "HTTP/1.1 $code ${if (code == 200) "OK" else "Error"}\r\n" +
                "Content-Type: $contentType; charset=utf-8\r\n" +
                "Content-Length: ${bytes.size}\r\n" +
                "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun pinPage(): String =
        """
        <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
        <title>M Music — Control remoto</title></head><body>
        <h1>M Music — Control remoto</h1>
        <p>Escribe el PIN que pusiste en M Music (Ajustes &gt; Control remoto):</p>
        <form action="/" method="get">
        <input type="password" name="pin" inputmode="numeric" autocomplete="off">
        <button type="submit">Entrar</button>
        </form></body></html>
        """.trimIndent()

    private fun controlPage(pin: String): String =
        """
        <!DOCTYPE html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
        <title>M Music — Control remoto</title>
        <style>body{font-family:sans-serif;max-width:480px;margin:40px auto;padding:0 16px}button{font-size:20px;padding:14px 22px;margin:6px}h1{font-size:24px}</style>
        </head><body>
        <h1>M Music — Control remoto</h1>
        <p id="song">Cargando…</p>
        <p>
        <button onclick="cmd('prev')">⏮ Anterior</button>
        <button onclick="cmd('toggle')">▶️ / ⏸</button>
        <button onclick="cmd('next')">Siguiente ⏭</button>
        </p>
        <p>Volumen: <input type="range" min="0" max="100" value="100" onchange="vol(this.value)"> <span id="vol">100</span>%</p>
        <script>
        const pin = "$pin";
        async function status(){const r=await fetch('/api/status?pin='+pin);const j=await r.json();document.getElementById('song').textContent=(j.playing?'▶️ ':'⏸ ')+j.title+' — '+j.artist;document.getElementById('vol').textContent=j.volume;}
        async function cmd(a){await fetch('/api/'+a+'?pin='+pin);status();}
        async function vol(v){await fetch('/api/volume?pin='+pin+'&value='+v);document.getElementById('vol').textContent=v;}
        status();setInterval(status,3000);
        </script></body></html>
        """.trimIndent()

    companion object {
        private const val TAG = "RemoteControl"
    }
}
