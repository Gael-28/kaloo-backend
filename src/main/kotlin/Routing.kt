package com.kaloo.backend

import com.kaloo.GeminiService
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

// Nuevas tablas en Neon (se crean automáticamente sin afectar UsersTable)
object MembershipsTable : Table("kaloo_memberships") {
    val username = varchar("username", 100).uniqueIndex()
    val plan = varchar("plan", 50)
    val startDate = varchar("start_date", 30)
    val endDate = varchar("end_date", 30)
    override val primaryKey = PrimaryKey(username)
}

object ClientPlansTable : Table("kaloo_client_plans") {
    val id = integer("id").autoIncrement()
    val clientUsername = varchar("client_username", 100)
    val tipo = varchar("tipo", 30)
    val title = varchar("title", 200)
    val content = text("content")
    val coachNote = text("coach_note")
    val sender = varchar("sender", 100)
    val createdAt = varchar("created_at", 40)
    override val primaryKey = PrimaryKey(id)
}

object RoutineCalendarTable : Table("kaloo_routine_calendar") {
    val id = integer("id").autoIncrement()
    val username = varchar("username", 100)
    val dateStr = varchar("date_str", 20)
    val routineTitle = varchar("routine_title", 150)
    val notes = text("notes")
    val completed = bool("completed").default(false)
    override val primaryKey = PrimaryKey(id)
}

object AttendanceLogsTable : Table("kaloo_attendance_logs") {
    val id = integer("id").autoIncrement()
    val username = varchar("username", 100)
    val dateStr = varchar("date_str", 20)
    override val primaryKey = PrimaryKey(id)
}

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
    val altura: Double = 1.70,
    val membresia: String = "Mensual"
)

@Serializable
data class MembershipStatusResponse(
    val username: String,
    val plan: String,
    val startDate: String,
    val endDate: String,
    val daysRemaining: Long,
    val isExpiringSoon: Boolean,
    val isExpired: Boolean,
    val notificationMessage: String? = null
)

@Serializable
data class RenewMembershipRequest(
    val username: String,
    val plan: String
)

@Serializable
data class SavedPlanItem(
    val id: Int,
    val clientUsername: String,
    val tipo: String,
    val title: String,
    val content: String,
    val coachNote: String,
    val sender: String,
    val createdAt: String
)

@Serializable
data class SavePlanRequest(
    val clientUsername: String,
    val tipo: String,
    val title: String,
    val content: String,
    val coachNote: String = "",
    val sender: String = "Coach IA"
)

@Serializable
data class DeleteIdRequest(val id: Int)

@Serializable
data class CalendarRoutineItem(
    val id: Int,
    val username: String,
    val dateStr: String,
    val routineTitle: String,
    val notes: String,
    val completed: Boolean
)

@Serializable
data class SaveCalendarRoutineRequest(
    val username: String,
    val dateStr: String,
    val routineTitle: String,
    val notes: String = ""
)

@Serializable
data class AttendanceDayMetric(
    val dateStr: String,
    val label: String,
    val count: Int
)

@Serializable
data class ClientAttendanceMetric(
    val username: String,
    val nombre: String,
    val totalDays: Int
)

@Serializable
data class AdminAnalyticsResponse(
    val last7Days: List<AttendanceDayMetric>,
    val topClients: List<ClientAttendanceMetric>,
    val activeMemberships: Int,
    val expiringSoonMemberships: Int,
    val expiredMemberships: Int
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
    val altura: Double,
    val membershipPlan: String = "Mensual",
    val membershipEndDate: String = "",
    val daysRemaining: Long = 30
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

@Serializable
data class CoachQuestionItem(
    val id: String,
    val clientUsername: String,
    val clientName: String,
    val question: String,
    val answer: String? = null,
    val answeredBy: String? = null,
    val createdAt: String
)

@Serializable
data class CreateCoachQuestionRequest(
    val clientUsername: String,
    val clientName: String,
    val question: String
)

@Serializable
data class ReplyCoachQuestionRequest(
    val questionId: String,
    val coachUsername: String,
    val answer: String
)

private val appZone: ZoneId = ZoneId.of("America/Mexico_City")
private val coachJson = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
private val coachLock = Any()
private val coachQuestionsFile = File("data").apply { mkdirs() }.let { File(it, "coach_questions.json") }
private val coachQuestionsSerializer = ListSerializer(CoachQuestionItem.serializer())

private val coachQuestionsList: MutableList<CoachQuestionItem> by lazy {
    if (coachQuestionsFile.exists()) {
        runCatching {
            coachJson.decodeFromString(coachQuestionsSerializer, coachQuestionsFile.readText()).toMutableList()
        }.getOrElse { mutableListOf() }
    } else {
        mutableListOf()
    }
}

private fun saveCoachQuestions() {
    coachQuestionsFile.writeText(coachJson.encodeToString(coachQuestionsSerializer, coachQuestionsList))
}

private fun planDurationDays(planName: String): Long {
    return when (planName.trim().lowercase()) {
        "visita" -> 1L
        "semanal" -> 7L
        "anual" -> 365L
        else -> 30L
    }
}

private fun normalizePlanName(raw: String): String {
    return when (raw.trim().lowercase()) {
        "visita" -> "Visita"
        "semanal" -> "Semanal"
        "anual" -> "Anual"
        else -> "Mensual"
    }
}

private fun buildMembershipStatus(username: String, plan: String, startStr: String, endStr: String): MembershipStatusResponse {
    val today = LocalDate.now(appZone)
    val endDate = runCatching { LocalDate.parse(endStr) }.getOrElse { today.plusDays(30) }
    val daysRem = ChronoUnit.DAYS.between(today, endDate)
    val expiringSoon = daysRem in 0L..1L
    val expired = daysRem < 0L
    val notif = when {
        expired -> "Tu suscripción ($plan) venció el $endStr. Renuévala con el administrador."
        daysRem == 1L -> "¡Aviso importante! Falta 1 día para que venza tu suscripción ($plan)."
        daysRem == 0L -> "¡Aviso importante! Tu suscripción ($plan) vence hoy ($endStr)."
        else -> null
    }
    return MembershipStatusResponse(
        username = username,
        plan = plan,
        startDate = startStr,
        endDate = endStr,
        daysRemaining = daysRem,
        isExpiringSoon = expiringSoon,
        isExpired = expired,
        notificationMessage = notif
    )
}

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

    runCatching {
        transaction {
            SchemaUtils.create(
                MembershipsTable,
                ClientPlansTable,
                RoutineCalendarTable,
                AttendanceLogsTable
            )
        }
    }

    routing {
        post("/login") {
            val request = call.receive<LoginRequest>()
            val cleanUser = request.username.trim().removePrefix("@")
            val cleanPass = request.password.trim()

            val userFound = transaction {
                UsersTable.selectAll()
                    .firstOrNull {
                        it[UsersTable.username].equals(cleanUser, ignoreCase = true) &&
                                it[UsersTable.password] == cleanPass
                    }
                    ?.let {
                        AuthResponse(
                            success = true,
                            username = it[UsersTable.username],
                            role = it[UsersTable.role]
                        )
                    }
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

        // Lista real de usuarios con estado de membresía
        get("/api/admin/users") {
            val users = transaction {
                val membershipsByUser = MembershipsTable.selectAll().associateBy { it[MembershipsTable.username] }
                val today = LocalDate.now(appZone)

                UsersTable.selectAll()
                    .orderBy(UsersTable.id)
                    .map { row ->
                        val uname = row[UsersTable.username]
                        val mem = membershipsByUser[uname]
                        val plan = mem?.get(MembershipsTable.plan) ?: "Mensual"
                        val endStr = mem?.get(MembershipsTable.endDate) ?: today.plusDays(30).toString()
                        val endLocal = runCatching { LocalDate.parse(endStr) }.getOrElse { today.plusDays(30) }
                        val daysRem = ChronoUnit.DAYS.between(today, endLocal)

                        AdminUserItem(
                            id = row[UsersTable.id],
                            username = uname,
                            nombre = row[UsersTable.nombre],
                            role = row[UsersTable.role],
                            objetivo = row[UsersTable.objetivo],
                            peso = row[UsersTable.peso],
                            altura = row[UsersTable.altura],
                            membershipPlan = plan,
                            membershipEndDate = endStr,
                            daysRemaining = daysRem
                        )
                    }
            }
            call.respond(HttpStatusCode.OK, users)
        }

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

        post("/api/admin/users/delete") {
            val req = call.receive<DeleteUserRequest>()
            val cleanUser = req.username.trim()

            if (cleanUser.equals("admin", ignoreCase = true)) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse(false, "No se puede eliminar la cuenta admin"))
                return@post
            }

            val deleted = transaction {
                MembershipsTable.deleteWhere { MembershipsTable.username eq cleanUser }
                UsersTable.deleteWhere { UsersTable.username eq cleanUser } > 0
            }

            if (deleted) {
                call.respond(HttpStatusCode.OK, ApiResponse(true, "Usuario eliminado"))
            } else {
                call.respond(HttpStatusCode.NotFound, ApiResponse(false, "Usuario no encontrado"))
            }
        }

        // Membresías y notificaciones
        get("/api/membership/{username}") {
            val uname = call.parameters["username"].orEmpty().trim()
            val status = transaction {
                val today = LocalDate.now(appZone)
                val existing = MembershipsTable.selectAll()
                    .where { MembershipsTable.username eq uname }
                    .singleOrNull()

                if (existing != null) {
                    buildMembershipStatus(
                        username = uname,
                        plan = existing[MembershipsTable.plan],
                        startStr = existing[MembershipsTable.startDate],
                        endStr = existing[MembershipsTable.endDate]
                    )
                } else {
                    val startStr = today.toString()
                    val endStr = today.plusDays(30).toString()
                    MembershipsTable.insert {
                        it[username] = uname
                        it[plan] = "Mensual"
                        it[startDate] = startStr
                        it[endDate] = endStr
                    }
                    buildMembershipStatus(uname, "Mensual", startStr, endStr)
                }
            }
            call.respond(HttpStatusCode.OK, status)
        }

        post("/api/membership/renew") {
            val req = call.receive<RenewMembershipRequest>()
            val uname = req.username.trim()
            val cleanPlan = normalizePlanName(req.plan)
            val today = LocalDate.now(appZone)
            val startStr = today.toString()
            val endStr = today.plusDays(planDurationDays(cleanPlan)).toString()

            val status = transaction {
                val exists = MembershipsTable.selectAll().any { it[MembershipsTable.username] == uname }
                if (exists) {
                    MembershipsTable.update({ MembershipsTable.username eq uname }) {
                        it[plan] = cleanPlan
                        it[startDate] = startStr
                        it[endDate] = endStr
                    }
                } else {
                    MembershipsTable.insert {
                        it[username] = uname
                        it[plan] = cleanPlan
                        it[startDate] = startStr
                        it[endDate] = endStr
                    }
                }
                buildMembershipStatus(uname, cleanPlan, startStr, endStr)
            }
            call.respond(HttpStatusCode.OK, status)
        }

        // Guardar dietas/rutinas recomendadas por IA o enviadas por el Entrenador
        get("/api/plans/{username}") {
            val uname = call.parameters["username"].orEmpty().trim()
            val list = transaction {
                ClientPlansTable.selectAll()
                    .where { ClientPlansTable.clientUsername eq uname }
                    .orderBy(ClientPlansTable.id, SortOrder.DESC)
                    .map {
                        SavedPlanItem(
                            id = it[ClientPlansTable.id],
                            clientUsername = it[ClientPlansTable.clientUsername],
                            tipo = it[ClientPlansTable.tipo],
                            title = it[ClientPlansTable.title],
                            content = it[ClientPlansTable.content],
                            coachNote = it[ClientPlansTable.coachNote],
                            sender = it[ClientPlansTable.sender],
                            createdAt = it[ClientPlansTable.createdAt]
                        )
                    }
            }
            call.respond(HttpStatusCode.OK, list)
        }

        post("/api/plans/save") {
            val req = call.receive<SavePlanRequest>()
            if (req.clientUsername.isBlank() || req.content.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse(false, "Contenido vacío"))
                return@post
            }
            val nowStr = OffsetDateTime.now(appZone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
            transaction {
                ClientPlansTable.insert {
                    it[clientUsername] = req.clientUsername.trim()
                    it[tipo] = req.tipo.trim().uppercase()
                    it[title] = req.title.trim().ifBlank { "Plan personalizado" }
                    it[content] = req.content.trim()
                    it[coachNote] = req.coachNote.trim()
                    it[sender] = req.sender.trim().ifBlank { "Coach IA" }
                    it[createdAt] = nowStr
                }
            }
            call.respond(HttpStatusCode.OK, ApiResponse(true, "Plan guardado correctamente"))
        }

        post("/api/plans/delete") {
            val req = call.receive<DeleteIdRequest>()
            transaction {
                ClientPlansTable.deleteWhere { ClientPlansTable.id eq req.id }
            }
            call.respond(HttpStatusCode.OK, ApiResponse(true, "Plan eliminado"))
        }

        // Calendario de rutinas del cliente
        get("/api/calendar/{username}") {
            val uname = call.parameters["username"].orEmpty().trim()
            val items = transaction {
                RoutineCalendarTable.selectAll()
                    .where { RoutineCalendarTable.username eq uname }
                    .orderBy(RoutineCalendarTable.id, SortOrder.ASC)
                    .map {
                        CalendarRoutineItem(
                            id = it[RoutineCalendarTable.id],
                            username = it[RoutineCalendarTable.username],
                            dateStr = it[RoutineCalendarTable.dateStr],
                            routineTitle = it[RoutineCalendarTable.routineTitle],
                            notes = it[RoutineCalendarTable.notes],
                            completed = it[RoutineCalendarTable.completed]
                        )
                    }
            }
            call.respond(HttpStatusCode.OK, items)
        }

        post("/api/calendar/save") {
            val req = call.receive<SaveCalendarRoutineRequest>()
            if (req.username.isBlank() || req.dateStr.isBlank() || req.routineTitle.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse(false, "Datos incompletos"))
                return@post
            }
            transaction {
                RoutineCalendarTable.insert {
                    it[username] = req.username.trim()
                    it[dateStr] = req.dateStr.trim()
                    it[routineTitle] = req.routineTitle.trim()
                    it[notes] = req.notes.trim()
                    it[completed] = false
                }
            }
            call.respond(HttpStatusCode.OK, ApiResponse(true, "Rutina agendada en calendario"))
        }

        post("/api/calendar/toggle") {
            val req = call.receive<DeleteIdRequest>()
            transaction {
                val current = RoutineCalendarTable.selectAll()
                    .where { RoutineCalendarTable.id eq req.id }
                    .singleOrNull()
                if (current != null) {
                    val nextVal = !current[RoutineCalendarTable.completed]
                    RoutineCalendarTable.update({ RoutineCalendarTable.id eq req.id }) {
                        it[completed] = nextVal
                    }
                }
            }
            call.respond(HttpStatusCode.OK, ApiResponse(true, "Estado actualizado"))
        }

        post("/api/calendar/delete") {
            val req = call.receive<DeleteIdRequest>()
            transaction {
                RoutineCalendarTable.deleteWhere { RoutineCalendarTable.id eq req.id }
            }
            call.respond(HttpStatusCode.OK, ApiResponse(true, "Rutina eliminada del calendario"))
        }

        // Registro de asistencia para analítica y gráficas del administrador
        post("/api/attendance/checkin") {
            val req = call.receive<DeleteUserRequest>()
            val uname = req.username.trim()
            val todayStr = LocalDate.now(appZone).toString()

            if (uname.isNotBlank()) {
                transaction {
                    val alreadyLogged = AttendanceLogsTable.selectAll()
                        .any { it[AttendanceLogsTable.username] == uname && it[AttendanceLogsTable.dateStr] == todayStr }
                    if (!alreadyLogged) {
                        AttendanceLogsTable.insert {
                            it[username] = uname
                            it[dateStr] = todayStr
                        }
                    }
                }
            }
            call.respond(HttpStatusCode.OK, ApiResponse(true, "Asistencia registrada"))
        }

        get("/api/admin/analytics") {
            val analytics = transaction {
                val today = LocalDate.now(appZone)
                val logs = AttendanceLogsTable.selectAll().map {
                    it[AttendanceLogsTable.username] to it[AttendanceLogsTable.dateStr]
                }
                val localeEs = Locale("es", "MX")

                val last7 = (6L downTo 0L).map { offset ->
                    val day = today.minusDays(offset)
                    val dStr = day.toString()
                    val dayLabel = day.dayOfWeek.getDisplayName(TextStyle.SHORT, localeEs)
                        .replace(".", "")
                        .replaceFirstChar { it.uppercase() }
                    val count = logs.count { it.second == dStr }
                    AttendanceDayMetric(dateStr = dStr, label = dayLabel, count = count)
                }

                val clients = UsersTable.selectAll().filter {
                    it[UsersTable.role].uppercase() !in listOf("ADMIN", "ADMINISTRADOR", "ENTRENADOR", "COACH")
                }

                val topClients = clients.map { row ->
                    val uname = row[UsersTable.username]
                    val nombre = row[UsersTable.nombre]
                    val daysCount = logs.count { it.first == uname }
                    ClientAttendanceMetric(username = uname, nombre = nombre, totalDays = daysCount)
                }.sortedByDescending { it.totalDays }

                val memberships = MembershipsTable.selectAll().associateBy { it[MembershipsTable.username] }
                var activeCount = 0
                var expiringCount = 0
                var expiredCount = 0

                clients.forEach { row ->
                    val uname = row[UsersTable.username]
                    val mem = memberships[uname]
                    val endStr = mem?.get(MembershipsTable.endDate) ?: today.plusDays(30).toString()
                    val endLocal = runCatching { LocalDate.parse(endStr) }.getOrElse { today.plusDays(30) }
                    val daysRem = ChronoUnit.DAYS.between(today, endLocal)
                    when {
                        daysRem < 0L -> expiredCount++
                        daysRem in 0L..1L -> {
                            activeCount++
                            expiringCount++
                        }
                        else -> activeCount++
                    }
                }

                AdminAnalyticsResponse(
                    last7Days = last7,
                    topClients = topClients,
                    activeMemberships = activeCount,
                    expiringSoonMemberships = expiringCount,
                    expiredMemberships = expiredCount
                )
            }
            call.respond(HttpStatusCode.OK, analytics)
        }

        // Consultas reales entre alumnos y entrenadores (un único hilo por cliente)
        get("/api/coach/questions") {
            val list = synchronized(coachLock) {
                coachQuestionsList.reversed()
            }
            call.respond(HttpStatusCode.OK, list)
        }

        // Crear o continuar la conversación única del cliente
        post("/api/coach/questions") {
            val req = call.receive<CreateCoachQuestionRequest>()
            val cleanUser = req.clientUsername.trim()
            val cleanName = req.clientName.trim().ifBlank { cleanUser }
            val cleanText = req.question.trim()

            if (cleanUser.isBlank() || cleanText.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse(false, "Mensaje vacío"))
                return@post
            }

            val nowStr = OffsetDateTime.now(appZone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))

            synchronized(coachLock) {
                val existingItems = coachQuestionsList.filter {
                    it.clientUsername.equals(cleanUser, ignoreCase = true)
                }

                if (existingItems.isNotEmpty()) {
                    val baseItem = existingItems.first()
                    val mergedHistory = existingItems.joinToString("\n") { it.question }
                    val updatedHistory = "$mergedHistory\n$cleanName: $cleanText"

                    coachQuestionsList.removeAll {
                        it.clientUsername.equals(cleanUser, ignoreCase = true)
                    }
                    coachQuestionsList.add(
                        baseItem.copy(
                            clientName = cleanName,
                            question = updatedHistory,
                            answer = null, // Marca la conversación como pendiente para el entrenador
                            createdAt = nowStr
                        )
                    )
                } else {
                    coachQuestionsList.add(
                        CoachQuestionItem(
                            id = UUID.randomUUID().toString(),
                            clientUsername = cleanUser,
                            clientName = cleanName,
                            question = "$cleanName: $cleanText",
                            answer = null,
                            answeredBy = null,
                            createdAt = nowStr
                        )
                    )
                }
                saveCoachQuestions()
            }

            call.respond(HttpStatusCode.OK, ApiResponse(true, "Mensaje enviado"))
        }

        // Responder dentro de la misma conversación
        post("/api/coach/questions/reply") {
            val req = call.receive<ReplyCoachQuestionRequest>()
            val qId = req.questionId.trim()
            val cleanCoach = req.coachUsername.trim()
            val cleanReply = req.answer.trim()

            if (qId.isBlank() || cleanReply.isBlank()) {
                call.respond(HttpStatusCode.BadRequest, ApiResponse(false, "Respuesta vacía"))
                return@post
            }

            val nowStr = OffsetDateTime.now(appZone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))

            val updated = synchronized(coachLock) {
                val index = coachQuestionsList.indexOfFirst { it.id == qId }
                if (index != -1) {
                    val existing = coachQuestionsList[index]
                    val updatedHistory = "${existing.question}\nEntrenador (@$cleanCoach): $cleanReply"
                    coachQuestionsList.removeAt(index)
                    coachQuestionsList.add(
                        existing.copy(
                            question = updatedHistory,
                            answer = cleanReply,
                            answeredBy = cleanCoach,
                            createdAt = nowStr
                        )
                    )
                    saveCoachQuestions()
                    true
                } else {
                    false
                }
            }

            if (updated) {
                call.respond(HttpStatusCode.OK, ApiResponse(true, "Respuesta enviada"))
            } else {
                call.respond(HttpStatusCode.NotFound, ApiResponse(false, "Conversación no encontrada"))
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
            val isTrainer = req.role.trim().uppercase() in listOf("ENTRENADOR", "COACH")
            val cleanRole = if (isTrainer) "ENTRENADOR" else "CLIENTE"
            val cleanPlan = normalizePlanName(req.membresia)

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
                    it[objetivo] = if (isTrainer) "Entrenador" else req.objetivo.trim().ifBlank { "Mantenimiento" }
                    it[peso] = if (isTrainer) 0.0 else req.peso
                    it[altura] = if (isTrainer) 0.0 else req.altura
                }

                if (!isTrainer) {
                    val today = LocalDate.now(appZone)
                    val end = today.plusDays(planDurationDays(cleanPlan))
                    MembershipsTable.insert {
                        it[username] = cleanUser
                        it[plan] = cleanPlan
                        it[startDate] = today.toString()
                        it[endDate] = end.toString()
                    }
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
                    .firstOrNull { it[UsersTable.username].equals(req.username.trim(), ignoreCase = true) }
                    ?.let {
                        UserProfileResponse(
                            username = it[UsersTable.username],
                            nombre = it[UsersTable.nombre],
                            objetivo = it[UsersTable.objetivo],
                            peso = it[UsersTable.peso],
                            altura = it[UsersTable.altura]
                        )
                    }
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
            val isError = textoIa.startsWith("Error") ||
                    textoIa.startsWith("El Coach IA") ||
                    textoIa.startsWith("No se pudo")

            call.respond(HttpStatusCode.OK, AiRecommendResponse(success = !isError, respuesta = textoIa))
        }
    }
}