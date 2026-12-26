package com.streambox.tv.ui.qr

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

data class QrLoginPayload(
    val name: String,
    val url: String,
    val username: String,
    val password: String,
    val isM3u: Boolean
)

class QrLoginServer(
    private val port: Int = 8787,
    private val onLoginReceived: (QrLoginPayload) -> Unit
) {
    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null

    fun getLoginUrl(): String? {
        val ip = getLocalIpAddress() ?: return null
        return "http://$ip:$port/"
    }

    fun start() {
        if (running) return
        running = true
        thread(isDaemon = true, name = "PMCanais-QrServer") {
            try {
                serverSocket = ServerSocket(port)
                while (running) {
                    val socket = serverSocket?.accept() ?: break
                    try {
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                        val requestLine = reader.readLine().orEmpty()
                        var contentLength = 0
                        while (true) {
                            val header = reader.readLine() ?: break
                            if (header.isEmpty()) break
                            if (header.lowercase().startsWith("content-length:")) {
                                contentLength = header.substringAfter(":").trim().toIntOrNull() ?: 0
                            }
                        }

                        val responseHtml = if (requestLine.startsWith("POST ")) {
                            val bodyChars = CharArray(contentLength)
                            if (contentLength > 0) reader.read(bodyChars, 0, contentLength)
                            val params = parseFormBody(String(bodyChars))
                            val url = params["url"].orEmpty().ifBlank { "http://luinsponps.com" }
                            val user = params["username"].orEmpty()
                            val pass = params["password"].orEmpty()
                            val name = params["name"].orEmpty().ifBlank { "Patoense TV" }
                            val isM3u = params["type"] == "m3u"
                            onLoginReceived(QrLoginPayload(name, url, user, pass, isM3u))
                            SUCCESS_HTML
                        } else {
                            FORM_HTML
                        }

                        val bytes = responseHtml.toByteArray(StandardCharsets.UTF_8)
                        val out = socket.getOutputStream()
                        out.write(
                            ("HTTP/1.1 200 OK\r\n" +
                                "Content-Type: text/html; charset=UTF-8\r\n" +
                                "Content-Length: ${bytes.size}\r\n" +
                                "Connection: close\r\n\r\n").toByteArray(StandardCharsets.UTF_8)
                        )
                        out.write(bytes)
                        out.flush()
                    } catch (_: Exception) {
                    } finally {
                        runCatching { socket.close() }
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun parseFormBody(body: String): Map<String, String> {
        return body.split("&").mapNotNull { pair ->
            val parts = pair.split("=", limit = 2)
            if (parts.size == 2) {
                URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8")
            } else null
        }.toMap()
    }

    private fun getLocalIpAddress(): String? {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val FORM_HTML = """
            <!doctype html>
            <html lang="pt-BR">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <title>Patoense TV — Login Rápido</title>
              <style>
                body { background:#090A0F; color:#F5F5F7; font-family:-apple-system,BlinkMacSystemFont,sans-serif; margin:0; padding:24px; display:flex; justify-content:center; }
                .card { width:100%; max-width:420px; background:#151822; border:1px solid rgba(255,255,255,.12); border-radius:20px; padding:24px; }
                h1 { margin:0 0 6px; font-size:24px; }
                p { margin:0 0 18px; color:#98989D; font-size:14px; }
                label { display:block; font-size:13px; color:#CBD5E1; margin:12px 0 4px; }
                input, select { width:100%; box-sizing:border-box; padding:12px 14px; border-radius:12px; border:1px solid rgba(255,255,255,.15); background:#0D1017; color:#fff; font-size:16px; }
                button { width:100%; margin-top:20px; padding:14px; border:0; border-radius:14px; background:#0A84FF; color:#fff; font-size:16px; font-weight:600; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Patoense TV</h1>
                <p>Preencha seu login no celular para enviar direto para a TV.</p>
                <form method="POST" action="/">
                  <label>Tipo de Lista</label>
                  <select name="type">
                    <option value="xtream">Xtream Codes (Usuário e Senha)</option>
                    <option value="m3u">Lista M3U8 (URL)</option>
                  </select>
                  <label>Nome do Perfil</label>
                  <input name="name" placeholder="Ex: Minha Casa" value="Patoense TV">
                  <label>URL do Servidor ou Lista M3U8</label>
                  <input name="url" value="http://luinsponps.com" required>
                  <label>Usuário (Xtream)</label>
                  <input name="username" placeholder="Seu usuário">
                  <label>Senha (Xtream)</label>
                  <input name="password" type="password" placeholder="Sua senha">
                  <button type="submit">Enviar para a TV</button>
                </form>
              </div>
            </body>
            </html>
        """.trimIndent()

        private val SUCCESS_HTML = """
            <!doctype html>
            <html lang="pt-BR">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <title>Enviado!</title>
              <style>
                body { background:#090A0F; color:#F5F5F7; font-family:-apple-system,BlinkMacSystemFont,sans-serif; margin:0; height:100vh; display:flex; align-items:center; justify-content:center; text-align:center; padding:24px; }
                .card { background:#151822; border:1px solid rgba(255,255,255,.12); border-radius:20px; padding:32px; max-width:360px; }
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Tudo pronto! ✅</h1>
                <p>Seus dados foram enviados para a TV. Já pode olhar para a tela da <strong>Patoense TV</strong>!</p>
              </div>
            </body>
            </html>
        """.trimIndent()
    }
}
