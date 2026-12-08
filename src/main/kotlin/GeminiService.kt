package com.kaloo

import io.ktor.client.*
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

class GeminiService(private val apiKey: String) {

    private val client = HttpClient {
        install(HttpTimeout) {
            requestTimeoutMillis = 45_000
            connectTimeoutMillis = 15_000
            socketTimeoutMillis = 45_000
        }
    }

    private val json = Json { ignoreUnknownKeys = true }

    // Si un modelo tiene alta demanda (HTTP 503/429), pasa automáticamente al siguiente
    private val models = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-2.0-flash"
    )

    suspend fun generateContent(prompt: String): String {
        if (apiKey.isBlank()) {
            return "Error de configuración: Falta GEMINI_API_KEY en el servidor."
        }

        val payload = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject {
                    putJsonArray("parts") {
                        addJsonObject {
                            put("text", prompt)
                        }
                    }
                }
            }
        }.toString()

        var lastError = "El asistente tiene alta demanda en este momento. Intenta de nuevo en unos segundos."

        for (model in models) {
            repeat(2) { attempt ->
                try {
                    val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
                    val response: HttpResponse = client.post(url) {
                        contentType(ContentType.Application.Json)
                        setBody(payload)
                    }

                    val bodyText = response.bodyAsText()

                    if (response.status.isSuccess()) {
                        val parsed = json.parseToJsonElement(bodyText).jsonObject
                        val text = parsed["candidates"]
                            ?.jsonArray?.firstOrNull()
                            ?.jsonObject?.get("content")
                            ?.jsonObject?.get("parts")
                            ?.jsonArray?.firstOrNull()
                            ?.jsonObject?.get("text")
                            ?.jsonPrimitive?.contentOrNull

                        if (!text.isNullOrBlank()) {
                            return text.trim()
                        }
                    } else if (response.status.value in listOf(429, 500, 503, 504)) {
                        lastError = "El Coach IA está saturado temporalmente (HTTP ${response.status.value}). Intenta de nuevo en unos segundos."
                        delay(800L * (attempt + 1))
                    } else {
                        return "No se pudo generar la respuesta (HTTP ${response.status.value})."
                    }
                } catch (_: Exception) {
                    lastError = "Error de conexión con el servicio de IA. Intenta de nuevo."
                    delay(600L)
                }
            }
        }

        return lastError
    }
}