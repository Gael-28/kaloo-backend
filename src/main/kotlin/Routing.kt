package com.kaloo.backend

import com.kaloo.GeminiService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction

@Serializable
data class LoginRequest(val username: String, val password: String)

@Serializable
data class AuthResponse(
    val success: Boolean,
    val username: String? = null,
    val role: String? = null,
    val message: String? = null
)

@Serializable
data class RegisterRequest(
    val username: String,
    val password: String,
    val nombre: String = "",
    val objetivo: String = "Mantenimiento",
    val peso: Double = 70.0,
    val altura: Double = 1.70
)

@Serializable
data class UserProfileResponse(
    val username: String,
    val nombre: String,
    val objetivo: String,
    val peso: Double,
    val altura: Double
)

@Serializable
data class AiRecommendRequest(
    val username: String,
    val tipo: String, // "dieta", "rutina" o "consulta"
    val pregunta: String = ""
)

@Serializable
data class AiRecommendResponse(
    val success: Boolean,
    val respuesta: String
)

fun Application.configureRouting() {
    val geminiService = GeminiService(System.getenv("GEMINI_API_KEY") ?: "")

    routing {
        post("/login") {
            val request = call.receive<LoginRequest>()
            val cleanUser = request.username.trim()
            val cleanPass = request.password.trim()

            val userFound = transaction {
                UsersTable.selectAll()
                    .where { (UsersTable.username eq cleanUser) and (UsersTable.password eq cleanPass) }
                    .map {
                        AuthResponse(
                            success = true,
                            username = it[UsersTable.username],
                            role = it[UsersTable.role]
                        )
                    }
                    .singleOrNull()
            }

            if (userFound != null) {
                call.respond(HttpStatusCode.OK, userFound)
            } else {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(success = false, message = "Credenciales incorrectas")
                )
            }
        }

        post("/register") {
            val req = call.receive<RegisterRequest>()
            val cleanUser = req.username.trim()
            val cleanPass = req.password.trim()

            if (cleanUser.isBlank() || cleanPass.isBlank()) {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(success = false, message = "Usuario y contraseña obligatorios")
                )
                return@post
            }

            val created = transaction {
                val exists = UsersTable.selectAll()
                    .where { UsersTable.username eq cleanUser }
                    .count() > 0
                if (exists) return@transaction false

                UsersTable.insert {
                    it[username] = cleanUser
                    it[password] = cleanPass
                    it[role] = "USER"
                    it[nombre] = req.nombre.ifBlank { cleanUser }
                    it[objetivo] = req.objetivo.ifBlank { "Mantenimiento" }
                    it[peso] = req.peso
                    it[altura] = req.altura
                }
                true
            }

            if (created) {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(
                        success = true,
                        username = cleanUser,
                        role = "USER",
                        message = "Registro exitoso"
                    )
                )
            } else {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(success = false, message = "Ese nombre de usuario ya existe")
                )
            }
        }

        get("/api/user/{username}") {
            val userParam = call.parameters["username"].orEmpty()
            val profile = transaction {
                UsersTable.selectAll()
                    .where { UsersTable.username eq userParam }
                    .map {
                        UserProfileResponse(
                            username = it[UsersTable.username],
                            nombre = it[UsersTable.nombre],
                            objetivo = it[UsersTable.objetivo],
                            peso = it[UsersTable.peso],
                            altura = it[UsersTable.altura]
                        )
                    }
                    .singleOrNull()
            }
            if (profile != null) {
                call.respond(HttpStatusCode.OK, profile)
            } else {
                call.respond(HttpStatusCode.NotFound, ApiResponse(false, "Usuario no encontrado"))
            }
        }

        post("/api/ai/recommend") {
            val req = call.receive<AiRecommendRequest>()
            val profile = transaction {
                UsersTable.selectAll()
                    .where { UsersTable.username eq req.username }
                    .map {
                        UserProfileResponse(
                            username = it[UsersTable.username],
                            nombre = it[UsersTable.nombre],
                            objetivo = it[UsersTable.objetivo],
                            peso = it[UsersTable.peso],
                            altura = it[UsersTable.altura]
                        )
                    }
                    .singleOrNull()
            }

            val contextoUsuario = if (profile != null) {
                "Usuario: ${profile.nombre}, Objetivo: ${profile.objetivo}, Peso: ${profile.peso} kg, Altura: ${profile.altura} m."
            } else {
                "Usuario general de gimnasio."
            }

            val prompt = when (req.tipo.lowercase()) {
                "dieta" -> "Eres el coach nutricional de la app Kaloo. $contextoUsuario Genera un plan de alimentación diario práctico (desayuno, comida, cena y snack) adaptado a su objetivo. Sé claro, directo y usa viñetas."
                "rutina" -> "Eres el entrenador personal de la app Kaloo. $contextoUsuario Diseña una rutina de entrenamiento efectiva para hoy con ejercicios, series y repeticiones adaptada a su objetivo. Sé claro y usa viñetas."
                else -> "Eres el asistente fitness de la app Kaloo. $contextoUsuario Responde de forma práctica y breve a esta consulta: ${req.pregunta}"
            }

            val textoIa = geminiService.generateContent(prompt)
            call.respond(HttpStatusCode.OK, AiRecommendResponse(success = true, respuesta = textoIa))
        }
    }
}