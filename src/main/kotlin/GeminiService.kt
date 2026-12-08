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

    // Lista de modelos en orden de prioridad; si uno devuelve 404 o 503, pasa al siguiente
    private val endpoints = listOf(
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent",
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash-lite:generateContent",
        "https://generativelanguage.googleapis.com/v1/models/gemini-1.5-flash:generateContent"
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

        var lastError = "El asistente IA está saturado en este momento. Intenta de nuevo en unos segundos."

        for (baseEndpoint in endpoints) {
            repeat(2) { attempt ->
                try {
                    val response: HttpResponse = client.post("$baseEndpoint?key=$apiKey") {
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
                    } else if (response.status.value in listOf(400, 403)) {
                        return "Error de clave API de Gemini (HTTP ${response.status.value}). Revisa GEMINI_API_KEY en Render."
                    } else {
                        // Ante 404, 429, 500, 503 o 504 prueba el siguiente modelo
                        lastError = "El Coach IA está ocupado temporalmente (HTTP ${response.status.value}). Intenta de nuevo."
                        delay(500L * (attempt + 1))
                    }
                } catch (_: Exception) {
                    lastError = "Error de conexión con el servicio de IA. Intenta de nuevo."
                    delay(500L)
                }
            }
        }

        return lastError
    }
}