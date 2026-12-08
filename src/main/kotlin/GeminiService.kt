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

    @Volatile
    private var cachedEndpoint: String? = null

    private val defaultEndpoints = listOf(
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent",
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-lite:generateContent",
        "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
    )

    private suspend fun discoverActiveEndpoints(): List<String> {
        return try {
            val res = client.get("https://generativelanguage.googleapis.com/v1beta/models?key=$apiKey")
            if (!res.status.isSuccess()) return emptyList()

            val root = json.parseToJsonElement(res.bodyAsText()).jsonObject
            val modelsArray = root["models"]?.jsonArray ?: return emptyList()

            modelsArray.mapNotNull { element ->
                val obj = element.jsonObject
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val methods = obj["supportedGenerationMethods"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?: emptyList()

                if ("generateContent" in methods && name.contains("gemini", ignoreCase = true)) {
                    "https://generativelanguage.googleapis.com/v1beta/$name:generateContent"
                } else {
                    null
                }
            }.sortedBy { url ->
                when {
                    url.contains("flash-lite", ignoreCase = true) -> 0
                    url.contains("flash", ignoreCase = true) -> 1
                    else -> 2
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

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

        val initialCandidates = buildList {
            cachedEndpoint?.let { add(it) }
            addAll(defaultEndpoints)
        }.distinct()

        var lastError = "El asistente IA está ocupado temporalmente. Intenta de nuevo en unos segundos."

        suspend fun tryEndpoints(endpoints: List<String>): String? {
            for (endpoint in endpoints) {
                repeat(2) { attempt ->
                    try {
                        val response: HttpResponse = client.post("$endpoint?key=$apiKey") {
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
                                cachedEndpoint = endpoint
                                return text.trim()
                            }
                        } else if (response.status.value in listOf(400, 403)) {
                            return "Error de clave API de Gemini (HTTP ${response.status.value}). Revisa GEMINI_API_KEY en Render."
                        } else {
                            lastError = "El Coach IA está ocupado temporalmente (HTTP ${response.status.value}). Intenta de nuevo."
                            delay(400L * (attempt + 1))
                        }
                    } catch (_: Exception) {
                        lastError = "Error de conexión con el servicio de IA. Intenta de nuevo."
                        delay(400L)
                    }
                }
            }
            return null
        }

        tryEndpoints(initialCandidates)?.let { return it }

        val discovered = discoverActiveEndpoints().filterNot { it in initialCandidates }
        if (discovered.isNotEmpty()) {
            tryEndpoints(discovered)?.let { return it }
        }

        return lastError
    }
}