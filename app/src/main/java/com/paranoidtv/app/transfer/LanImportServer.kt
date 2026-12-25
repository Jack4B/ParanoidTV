package com.paranoidtv.app.transfer

import com.paranoidtv.app.privacy.MemoryLogStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Lokalny, efemeryczny serwer HTTP/1.1 działający przez 60 sekund w sieci LAN
 * do szybkiego przesłania pliku `.conf` (WireGuard / Proton) lub linku VPS z telefonu przez QR.
 *
 * Bezpieczeństwo:
 * - Brak zewnętrznych serwerów — cały transfer odbywa się wyłącznie w lokalnym Wi-Fi/Ethernet.
 * - Losowy port efemeryczny + jednorazowy token URL (min. 8 znaków SecureRandom).
 * - Automatyczne zamknięcie po 60 sekundach lub po 10 błędnych próbach autoryzacji.
 * - Limit równoczesnych połączeń chroniący przed wyczerpaniem wątków/gniazd.
 */
class LanImportServer(
    private val maxConcurrentConnections: Int = MAX_CONCURRENT_CONNECTIONS,
    private val maxFailedAttempts: Int = MAX_FAILED_ATTEMPTS,
    private val onPayloadReceived: (content: String, filename: String?) -> Result<String>,
) {
    private val token: String = randomToken()
    private val failedAttempts = AtomicInteger(0)
    private val connectionSlots = Semaphore(maxConcurrentConnections.coerceAtLeast(1))

    internal val currentToken: String get() = token
    val isRunning: Boolean get() = running

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var running = false

    @Volatile
    private var deadlineNanos = 0L

    @Volatile
    var port: Int = 0
        private set

    private val _remainingSeconds = MutableStateFlow(WINDOW_SECONDS)
    val remainingSeconds: StateFlow<Int> = _remainingSeconds.asStateFlow()

    private val _expired = MutableStateFlow(false)
    val expired: StateFlow<Boolean> = _expired.asStateFlow()

    fun importUrl(): String? {
        val ip = lanIpv4() ?: return null
        val p = port.takeIf { it > 0 } ?: return null
        return "http://$ip:$p/$token"
    }

    fun start() {
        if (running) return
        running = true
        failedAttempts.set(0)
        _expired.value = false
        resetDeadline()

        thread(name = "paranoid-lan-accept", isDaemon = true) {
            try {
                val socket = ServerSocket(0)
                serverSocket = socket
                port = socket.localPort
                MemoryLogStore.info("Serwer importu QR LAN uruchomiony na porcie $port (60 s)")
                while (running) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    if (!connectionSlots.tryAcquire()) {
                        runCatching {
                            client.soTimeout = 1_000
                            respond(client.getOutputStream(), 503, "text/plain; charset=utf-8", "Too Many Connections")
                        }
                        runCatching { client.close() }
                        continue
                    }
                    thread(name = "paranoid-lan-conn", isDaemon = true) {
                        try {
                            handleClient(client)
                        } catch (e: Exception) {
                            MemoryLogStore.warn("Błąd połączenia importu LAN: ${e.javaClass.simpleName}")
                        } finally {
                            runCatching { client.close() }
                            connectionSlots.release()
                        }
                    }
                }
            } catch (e: Exception) {
                MemoryLogStore.error("Nie udało się uruchomić serwera QR LAN: ${e.message}")
                running = false
            }
        }

        thread(name = "paranoid-lan-timer", isDaemon = true) {
            while (running) {
                val leftMs = (deadlineNanos - System.nanoTime()) / 1_000_000L
                if (leftMs <= 0L) {
                    _remainingSeconds.value = 0
                    _expired.value = true
                    MemoryLogStore.info("Serwer importu QR LAN wygasł po 60 s")
                    stop()
                    return@thread
                }
                _remainingSeconds.value = ((leftMs + 999L) / 1000L).toInt()
                try {
                    Thread.sleep(500)
                } catch (_: InterruptedException) {
                    return@thread
                }
            }
        }
    }

    fun extendWindow() {
        if (running) {
            resetDeadline()
            _remainingSeconds.value = WINDOW_SECONDS
            _expired.value = false
        } else {
            start()
        }
    }

    fun stop() {
        running = false
        port = 0
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun resetDeadline() {
        deadlineNanos = System.nanoTime() + WINDOW_SECONDS * 1_000_000_000L
    }

    private fun handleClient(client: Socket) {
        client.soTimeout = READ_TIMEOUT_MS
        val input = client.getInputStream()
        val out = client.getOutputStream()

        val headerBytes = readHeaders(input) ?: run {
            respond(out, 400, "text/plain; charset=utf-8", "Bad Request")
            return
        }
        val lines = String(headerBytes, StandardCharsets.ISO_8859_1).split("\r\n")
        val requestLine = lines.firstOrNull()?.split(" ") ?: return
        if (requestLine.size < 2) {
            respond(out, 400, "text/plain; charset=utf-8", "Bad Request")
            return
        }
        val method = requestLine[0]
        val path = requestLine[1].substringBefore('?')

        var contentLength = 0
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0 && lines[i].substring(0, idx).trim().equals("Content-Length", ignoreCase = true)) {
                contentLength = lines[i].substring(idx + 1).trim().toIntOrNull() ?: 0
            }
        }

        val expectedPath = "/$token"
        val validToken = MessageDigest.isEqual(
            path.toByteArray(StandardCharsets.UTF_8),
            expectedPath.toByteArray(StandardCharsets.UTF_8),
        )
        if (!validToken) {
            val fails = failedAttempts.incrementAndGet()
            respond(out, 404, "text/plain; charset=utf-8", "Not Found")
            if (fails >= maxFailedAttempts) {
                MemoryLogStore.warn("Serwer importu QR LAN zamknięty po $fails błędnych próbach autoryzacji.")
                _remainingSeconds.value = 0
                _expired.value = true
                stop()
            }
            return
        }

        when (method) {
            "GET" -> respond(out, 200, "text/html; charset=utf-8", htmlPage())
            "POST" -> {
                if (contentLength <= 0 || contentLength > MAX_BODY_BYTES) {
                    respondJson(out, 400, false, "Pusta lub zbyt duża konfiguracja.")
                    return
                }
                val body = readBody(input, contentLength) ?: run {
                    respondJson(out, 400, false, "Niepełne dane żądania.")
                    return
                }
                val config = parseFormField(body, "config")?.trim().orEmpty()
                val filename = parseFormField(body, "filename")?.trim()?.takeIf { it.isNotEmpty() }
                if (config.isEmpty()) {
                    respondJson(out, 400, false, "Wklej zawartość pliku .conf lub wybierz plik.")
                    return
                }
                val result = onPayloadReceived(config, filename)
                result.fold(
                    onSuccess = { msg -> respondJson(out, 200, true, msg) },
                    onFailure = { err -> respondJson(out, 200, false, err.message ?: "Błąd importu") },
                )
            }

            else -> respond(out, 405, "text/plain; charset=utf-8", "Method Not Allowed")
        }
    }

    private fun readHeaders(input: InputStream): ByteArray? {
        val buf = ByteArrayOutputStream()
        var state = 0
        while (buf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) return if (buf.size() > 0) buf.toByteArray() else null
            buf.write(b)
            state = when {
                (state == 0 || state == 2) && b == '\r'.code -> state + 1
                (state == 1 || state == 3) && b == '\n'.code -> state + 1
                else -> 0
            }
            if (state == 4) {
                val arr = buf.toByteArray()
                return arr.copyOf(arr.size - 4)
            }
        }
        return null
    }

    private fun readBody(input: InputStream, length: Int): String? {
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = runCatching { input.read(buf, read, length - read) }.getOrDefault(-1)
            if (n <= 0) break
            read += n
        }
        return if (read < length) null else String(buf, StandardCharsets.UTF_8)
    }

    private fun respond(out: OutputStream, code: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val status = when (code) {
            200 -> "200 OK"
            400 -> "400 Bad Request"
            404 -> "404 Not Found"
            405 -> "405 Method Not Allowed"
            503 -> "503 Service Unavailable"
            else -> "$code Error"
        }
        val headers = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(headers.toByteArray(StandardCharsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun respondJson(out: OutputStream, code: Int, ok: Boolean, message: String) {
        val escaped = message
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
        respond(out, code, "application/json; charset=utf-8", """{"ok":$ok,"message":"$escaped"}""")
    }

    private fun parseFormField(body: String, field: String): String? {
        for (pair in body.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            if (pair.substring(0, eq) == field) {
                return runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull()
            }
        }
        return null
    }

    private fun htmlPage(): String = """
<!DOCTYPE html>
<html lang="pl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>ParanoidTV — Import profilu</title>
<style>
  body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; background: #0B0F14; color: #EAF2F6; margin: 0; padding: 24px; }
  .card { max-width: 560px; margin: 0 auto; background: #141B22; border: 1px solid #24313D; border-radius: 16px; padding: 24px; }
  h1 { margin: 0 0 4px; font-size: 22px; }
  h1 span { color: #4CC6D8; }
  .sub { color: #8A9BA8; font-size: 14px; margin: 0 0 18px; line-height: 1.45; }
  .file-btn { display: block; width: 100%; box-sizing: border-box; text-align: center; padding: 14px; border-radius: 12px; border: 1px dashed #4CC6D8; color: #4CC6D8; background: #0F161D; font-weight: 600; cursor: pointer; margin-bottom: 14px; }
  input[type=file] { display: none; }
  textarea { width: 100%; box-sizing: border-box; min-height: 180px; padding: 12px; border-radius: 12px; border: 1px solid #283643; background: #0D1218; color: #EAF2F6; font-family: monospace; font-size: 13px; resize: vertical; }
  button { width: 100%; margin-top: 14px; padding: 15px; border: none; border-radius: 12px; background: #56A7AC; color: #081316; font-size: 16px; font-weight: 700; cursor: pointer; }
  button:disabled { opacity: 0.5; }
  #status { margin-top: 14px; font-size: 14px; min-height: 20px; }
  .ok { color: #4ADE80; } .err { color: #F87171; }
</style>
</head>
<body>
<div class="card">
  <h1>Paranoid<span>TV</span> — Import</h1>
  <p class="sub">Wybierz plik <b>.conf</b> (Proton / WireGuard / AmneziaWG) albo wklej link <b>Auto-konfiguracji</b> (<code>paranoid://IP:8443/start.pconf#KOD</code>) lub link VPS (<code>vless://</code>, <code>hy2://</code>).</p>
  <label class="file-btn" for="fileInput">Wybierz plik .conf z telefonu</label>
  <input id="fileInput" type="file" accept=".conf,.wg,.txt,text/plain" onchange="loadFile(this)">
  <textarea id="cfg" placeholder="[Interface]&#10;PrivateKey = ...&#10;Address = 10.2.0.2/32&#10;&#10;[Peer]&#10;PublicKey = ...&#10;Endpoint = ...:51820"></textarea>
  <button id="sendBtn" onclick="sendConfig()">Wyślij na Android TV</button>
  <div id="status"></div>
</div>
<script>
  var selectedFilename = '';
  function loadFile(input) {
    var f = input.files && input.files[0];
    if (!f) return;
    selectedFilename = f.name || '';
    var reader = new FileReader();
    reader.onload = function(e) {
      document.getElementById('cfg').value = e.target.result || '';
      document.getElementById('status').textContent = 'Wczytano plik: ' + selectedFilename;
      document.getElementById('status').className = '';
    };
    reader.readAsText(f);
  }
  async function sendConfig() {
    var btn = document.getElementById('sendBtn');
    var st = document.getElementById('status');
    var cfg = document.getElementById('cfg').value.trim();
    if (!cfg) { st.textContent = 'Wklej konfigurację lub wybierz plik .conf.'; st.className = 'err'; return; }
    btn.disabled = true; st.textContent = 'Wysyłanie do ParanoidTV…'; st.className = '';
    try {
      var body = 'config=' + encodeURIComponent(cfg) + '&filename=' + encodeURIComponent(selectedFilename);
      var r = await fetch(location.pathname, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: body
      });
      var j = await r.json();
      if (j.ok) {
        st.textContent = '✓ ' + (j.message || 'Zaimportowano pomyślnie — sprawdź telewizor.');
        st.className = 'ok';
      } else {
        st.textContent = '✗ ' + (j.message || 'Nie udało się zaimportować.');
        st.className = 'err';
        btn.disabled = false;
      }
    } catch (e) {
      st.textContent = '✗ Brak połączenia z telewizorem (sprawdź czy telefon jest w tym samym Wi-Fi).';
      st.className = 'err';
      btn.disabled = false;
    }
  }
</script>
</body>
</html>
    """.trimIndent()

    companion object {
        const val WINDOW_SECONDS = 60
        const val MIN_TOKEN_LENGTH = 8
        const val TOKEN_LENGTH = 10
        const val MAX_FAILED_ATTEMPTS = 10
        const val MAX_CONCURRENT_CONNECTIONS = 4
        private const val MAX_BODY_BYTES = 256 * 1024
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val READ_TIMEOUT_MS = 10_000
        private const val TOKEN_ALPHABET = "23456789abcdefghjkmnpqrstuvwxyz"
        private val secureRandom = SecureRandom()

        internal fun randomToken(length: Int = TOKEN_LENGTH): String {
            require(length >= MIN_TOKEN_LENGTH) { "Token musi mieć min. $MIN_TOKEN_LENGTH znaków." }
            return (0 until length).map { TOKEN_ALPHABET[secureRandom.nextInt(TOKEN_ALPHABET.length)] }.joinToString("")
        }

        fun lanIpv4(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.asSequence()
                ?.filter { it.isUp && !it.isLoopback && !isVirtual(it.name) }
                ?.flatMap { it.inetAddresses.asSequence() }
                ?.filterIsInstance<Inet4Address>()
                ?.firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

        private fun isVirtual(name: String): Boolean =
            name.startsWith("tun") || name.startsWith("ppp") ||
                name.startsWith("rmnet") || name.startsWith("dummy")
    }
}
