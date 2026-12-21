package com.custom.agent.vision

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class OpenAiVisionLanguageProviderTest {
    @Test
    fun postsOpenAiCompatibleChatCompletionAndReadsContent() = runBlocking {
        val request = AtomicReference("")
        val server = ServerSocket(0)
        val worker = thread(isDaemon = true, name = "fake-openai-server") {
            server.accept().use { socket ->
                val input = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                val requestLine = input.readLine().orEmpty()
                var contentLength = 0
                var authorization = ""
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("Authorization:", ignoreCase = true)) authorization = line.substringAfter(':').trim()
                    if (line.startsWith("Content-Length:", ignoreCase = true)) contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
                val body = CharArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val count = input.read(body, read, contentLength - read)
                    if (count < 0) break
                    read += count
                }
                request.set("$requestLine\n$authorization\n${String(body, 0, read)}")
                val response = """{"choices":[{"message":{"role":"assistant","content":"  Reponse distante  "}}]}"""
                    .toByteArray(Charsets.UTF_8)
                val headers = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n" +
                    "Content-Length: ${response.size}\r\nConnection: close\r\n\r\n"
                socket.getOutputStream().apply {
                    write(headers.toByteArray(Charsets.UTF_8))
                    write(response)
                    flush()
                }
            }
        }
        try {
            val provider = OpenAiVisionLanguageProvider(
                baseUrl = { "http://127.0.0.1:${server.localPort}/v1" },
                apiKey = { "secret-test-token" },
                model = { "test-vlm" },
            )
            val answer = provider.generate("Que vois-tu ?", imagePath = null, systemPrompt = "Sois bref.", maxTokens = 64)
            assertEquals("Reponse distante", answer)
            worker.join(2_000)
            val captured = request.get()
            assertTrue(captured.startsWith("POST /v1/chat/completions HTTP/1.1"))
            assertTrue(captured.contains("Bearer secret-test-token"))
            assertTrue(captured.contains("\"model\":\"test-vlm\""))
            assertTrue(captured.contains("\"content\":\"Sois bref.\""))
            assertTrue(captured.contains("\"content\":\"Que vois-tu ?\""))
        } finally {
            server.close()
        }
    }
}
