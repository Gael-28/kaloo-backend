package com.kaloo.backend

import com.kaloo.GeminiService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update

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
    val role: String = "CLIENTE",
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
data class UpdateProfileRequest(
    val username: String,
    val nombre: String,
    val objetivo: String,
    val peso: Double,
    val altura: Double
)

@Serializable
data class AdminUserItem(
    val id: Int,
    val username: String,
    val nombre: String,
    val role: String,
    val objetivo: String,
    val peso: Double,
    val altura: Double
)

@Serializable
data class UpdateUserRoleRequest(
    val username: String,
    val role: String
)

@Serializable
data class DeleteUserRequest(
    val username: String
)

@Serializable
data class UsernameAvailabilityResponse(
    val available: Boolean,
    val suggestion: String,
    val message: String
)

@Serializable
data class RecoverUsernameRequest(val nombre: String)

@Serializable
data class RecoverUsernameResponse(
    val success: Boolean,
    val usernames: List<String> = emptyList(),
    val message: String
)

@Serializable
data class ResetPasswordRequest(
    val username: String,
    val nombre: String,
    val newPassword: String
)

@Serializable
data class AiRecommendRequest(
    val username: String,
    val tipo: String,
    val pregunta: String = ""
)

@Serializable
data class AiRecommendResponse(
    val success: Boolean,
    val respuesta: String
)

private fun slugifyUsername(raw: String): String {
    val replacements = mapOf(
        'á' to 'a', 'é' to 'e', 'í' to 'i', 'ó' to 'o', 'ú' to 'u',
        'ü' to 'u', 'ñ' to 'n'
    )
    return raw.trim()
        .lowercase()
        .map { replacements[it] ?: it }
        .joinToString("")
        .replace("\\s+".toRegex(), ".")
        .filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }
        .trim('.')
}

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

        // Lista real de usuarios registrados en Neon para el Panel de Administrador
        get("/api/admin/users") {
            val users = transaction {
                UsersTable.selectAll()
                    .orderBy(UsersTable.id)
                    .map {
                        AdminUserItem(
                            id = it[UsersTable.id],
                            username = it[UsersTable.username],
                            nombre = it[UsersTable.nombre],
                            role = it[UsersTable.role],
                            objetivo = it[UsersTable.objetivo],
                            peso = it[UsersTable.peso],
                            altura = it[UsersTable.altura]
                        )
                    }
            }
            call.respond(HttpStatusCode.OK, users)
        }

        // Cambiar el rol de un usuario (CLIENTE / ENTRENADOR / ADMIN)
        post("/api/admin/users/role") {
            val req = call.receive<UpdateUserRoleRequest>()
            val cleanUser = req.username.trim()
            val newRole = req.role.trim().uppercase()

            val updated = transaction {
                UsersTable.update({ UsersTable.username eq cleanUser }) {
                    it[role] = newRole
                } > 0
            }

            if (updated) {
                call.respond(HttpStatusCode.OK, ApiResponse(true, "Rol actualizado a $newRole"))
            } else {
                call.respond(HttpStatusCode.NotFound, ApiResponse(false, "Usuario no encontrado"))
            }
        }

        // Eliminar un usuario desde el Panel de Administrador
        post("/api/admin/users/delete") {
            val req = call.receive<DeleteUserRequest>()
            val cleanUser = req.username.trim()

            if (cleanUser.equals("admin", ignoreCase = true)) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse(false, "No se puede eliminar la cuenta admin"))
                return@post
            }

            val deleted = transaction {
                UsersTable.deleteWhere { UsersTable.username eq cleanUser } > 0
            }

            if (deleted) {
                call.respond(HttpStatusCode.OK, ApiResponse(true, "Usuario eliminado"))
            } else {
                call.respond(HttpStatusCode.NotFound, ApiResponse(false, "Usuario no encontrado"))
            }
        }

        post("/api/auth/recover-username") {
            val req = call.receive<RecoverUsernameRequest>()
            val cleanName = req.nombre.trim()

            if (cleanName.isBlank()) {
                call.respond(
                    HttpStatusCode.OK,
                    RecoverUsernameResponse(false, emptyList(), "Ingresa tu nombre completo")
                )
                return@post
            }

            val foundUsers = transaction {
                UsersTable.selectAll()
                    .filter { it[UsersTable.nombre].trim().equals(cleanName, ignoreCase = true) }
                    .map { it[UsersTable.username] }
            }

            if (foundUsers.isNotEmpty()) {
                call.respond(
                    HttpStatusCode.OK,
                    RecoverUsernameResponse(
                        success = true,
                        usernames = foundUsers,
                        message = "Cuenta encontrada"
                    )
                )
            } else {
                call.respond(
                    HttpStatusCode.OK,
                    RecoverUsernameResponse(
                        success = false,
                        usernames = emptyList(),
                        message = "No encontramos ninguna cuenta con ese nombre"
                    )
                )
            }
        }

        post("/api/auth/reset-password") {
            val req = call.receive<ResetPasswordRequest>()
            val cleanUser = req.username.trim().removePrefix("@")
            val cleanName = req.nombre.trim()
            val cleanNewPass = req.newPassword.trim()

            if (cleanUser.isBlank() || cleanName.isBlank() || cleanNewPass.isBlank()) {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(success = false, message = "Completa todos los campos")
                )
                return@post
            }

            val exactUsername = transaction {
                val match = UsersTable.selectAll().firstOrNull {
                    it[UsersTable.username].equals(cleanUser, ignoreCase = true) &&
                            it[UsersTable.nombre].trim().equals(cleanName, ignoreCase = true)
                } ?: return@transaction null

                val realUser = match[UsersTable.username]
                UsersTable.update({ UsersTable.username eq realUser }) {
                    it[password] = cleanNewPass
                }
                realUser
            }

            if (exactUsername != null) {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(
                        success = true,
                        username = exactUsername,
                        message = "Contraseña actualizada. Ya puedes iniciar sesión."
                    )
                )
            } else {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(
                        success = false,
                        message = "El usuario y el nombre completo no coinciden"
                    )
                )
            }
        }

        get("/api/users/availability") {
            val requestedUser = call.request.queryParameters["username"].orEmpty().trim()
            val fullName = call.request.queryParameters["nombre"].orEmpty().trim()

            val response = transaction {
                val existingLower = UsersTable.selectAll()
                    .map { it[UsersTable.username].lowercase() }
                    .toSet()

                val baseFromName = slugifyUsername(fullName).ifBlank { "atleta" }
                var candidate = baseFromName
                var counter = 1
                while (candidate.lowercase() in existingLower) {
                    candidate = "$baseFromName$counter"
                    counter++
                }

                if (requestedUser.isBlank()) {
                    UsernameAvailabilityResponse(
                        available = false,
                        suggestion = candidate,
                        message = "Ingresa un nombre de usuario"
                    )
                } else if (requestedUser.lowercase() in existingLower) {
                    UsernameAvailabilityResponse(
                        available = false,
                        suggestion = candidate,
                        message = "El usuario '@$requestedUser' ya está en uso"
                    )
                } else {
                    UsernameAvailabilityResponse(
                        available = true,
                        suggestion = candidate,
                        message = "Usuario disponible"
                    )
                }
            }

            call.respond(HttpStatusCode.OK, response)
        }

        post("/register") {
            val req = call.receive<RegisterRequest>()
            val cleanUser = req.username.trim()
            val cleanPass = req.password.trim()
            val cleanRole = when (req.role.trim().uppercase()) {
                "ENTRENADOR", "COACH" -> "ENTRENADOR"
                else -> "CLIENTE"
            }

            if (cleanUser.isBlank() || cleanPass.isBlank()) {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(success = false, message = "Usuario y contraseña obligatorios")
                )
                return@post
            }

            val created = transaction {
                val exists = UsersTable.selectAll()
                    .any { it[UsersTable.username].equals(cleanUser, ignoreCase = true) }
                if (exists) return@transaction false

                UsersTable.insert {
                    it[username] = cleanUser
                    it[password] = cleanPass
                    it[role] = cleanRole
                    it[nombre] = req.nombre.trim().ifBlank { cleanUser }
                    it[objetivo] = req.objetivo.trim().ifBlank { "Mantenimiento" }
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
                        role = cleanRole,
                        message = "Registro exitoso"
                    )
                )
            } else {
                call.respond(
                    HttpStatusCode.OK,
                    AuthResponse(success = false, message = "Ese nombre de usuario ya existe, elige otro")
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

        post("/api/user/update") {
            val req = call.receive<UpdateProfileRequest>()
            val cleanUser = req.username.trim()

            val updatedProfile = transaction {
                val updatedRows = UsersTable.update({ UsersTable.username eq cleanUser }) {
                    it[nombre] = req.nombre.trim().ifBlank { cleanUser }
                    it[objetivo] = req.objetivo.trim().ifBlank { "Mantenimiento" }
                    it[peso] = req.peso
                    it[altura] = req.altura
                }
                if (updatedRows == 0) return@transaction null

                UsersTable.selectAll()
                    .where { UsersTable.username eq cleanUser }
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

            if (updatedProfile != null) {
                call.respond(HttpStatusCode.OK, updatedProfile)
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