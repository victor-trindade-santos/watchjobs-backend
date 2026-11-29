package com.watchjobs.controller

import com.watchjobs.dto.request.DeleteAccountRequest
import com.watchjobs.dto.request.ForgotPasswordRequest
import com.watchjobs.dto.request.GoogleAuthRequest
import com.watchjobs.dto.request.ResetPasswordRequest
import com.watchjobs.dto.request.SigninRequest
import com.watchjobs.dto.response.AuthResponse
import com.watchjobs.exception.AuthFlowException
import com.watchjobs.exception.ServiceUnavailableException
import com.watchjobs.mail.LogMailer
import com.watchjobs.mail.Mailer
import com.watchjobs.profile.ExperienceRequest
import com.watchjobs.profile.ExperienceType
import com.watchjobs.profile.PreferencesRequest
import com.watchjobs.profile.PreferredWorkMode
import com.watchjobs.profile.SkillLevel
import com.watchjobs.profile.UserSkillRequest
import com.watchjobs.security.GoogleIdTokenValidator
import com.watchjobs.security.GoogleIdentity
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.context.TestPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.ResultActionsDsl
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// POST /auth/google com o verificador do token substituído por mock (sem rede e sem Google real).
@TestPropertySource(properties = ["app.mail.mode=log", "app.profile-setup.enforce=true"])
class AuthGooglePostgresTest : AuthSessionPostgresTestSupport() {
    @MockitoBean
    private lateinit var validator: GoogleIdTokenValidator

    @Autowired
    private lateinit var mailer: Mailer

    private val googleUserIds = mutableListOf<Int>()

    @AfterEach
    fun cleanupGoogleUsers() {
        googleUserIds.forEach { jdbc.update("delete from core.users where users_id = ?", it) }
        googleUserIds.clear()
    }

    @Test
    fun `new email creates the account with no password or birth date`() {
        val email = newEmail()
        val sub = newSub()
        accept("tok", GoogleIdentity(sub, email, true, "Maya", "Rendell", "Maya Rendell"))

        val auth = google("tok").andExpect {
            status { isCreated() }
            jsonPath("$.newUser") { value(true) }
            jsonPath("$.tokenType") { value("Bearer") }
            jsonPath("$.user.email") { value(email) }
            jsonPath("$.user.firstName") { value("Maya") }
            jsonPath("$.user.lastName") { value("Rendell") }
            jsonPath("$.user.hasPassword") { value(false) }
            jsonPath("$.user.birthDate") { value(null) }
        }.auth()

        val row = jdbc.queryForMap("select password, birth_date, email_verified_at, last_login_at from core.users where users_id = ?", auth.user.id)
        assertNull(row["password"])
        assertNull(row["birth_date"])
        assertNotNull(row["email_verified_at"])
        assertNotNull(row["last_login_at"])
        assertEquals(1, count("core.user_identity", auth.user.id))
        assertEquals(sub, jdbc.queryForObject("select provider_subject from core.user_identity where users_id = ?", String::class.java, auth.user.id))
        assertEquals(1, count("core.notification_preference", auth.user.id))
        assertEquals(1, count("core.refresh_token", auth.user.id))
        mockMvc.get("/me") { header("Authorization", "Bearer ${auth.token}") }.andExpect {
            status { isOk() }
            jsonPath("$.hasPassword") { value(false) }
        }
    }

    @Test
    fun `invalid token, unavailable verifier and blank token are rejected`() {
        given(validator.verify("ruim")).willThrow(
            AuthFlowException("INVALID_GOOGLE_TOKEN", "Token do Google inválido ou expirado", HttpStatus.UNAUTHORIZED)
        )
        google("ruim").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_GOOGLE_TOKEN") }
        }
        given(validator.verify("sem-ids")).willThrow(ServiceUnavailableException("Login com Google indisponível no momento"))
        google("sem-ids").andExpect {
            status { isServiceUnavailable() }
            jsonPath("$.code") { value("SERVICE_UNAVAILABLE") }
        }
        google("").andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("VALIDATION_ERROR") }
        }
        google("x".repeat(4097)).andExpect { status { isBadRequest() } }
    }

    @Test
    fun `unverified email gets 403 and nothing is written, even for an existing account`() {
        val fresh = newEmail()
        accept("novo", GoogleIdentity(newSub(), fresh, false, "Ana", null, null))
        google("novo").andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("GOOGLE_EMAIL_NOT_VERIFIED") }
        }
        assertEquals(0, jdbc.queryForObject("select count(*) from core.users where email = ?", Int::class.java, fresh))

        val existing = signupAndLogin()
        accept("vinculo", GoogleIdentity(newSub(), existing.user.email, false, "Ana", null, null))
        google("vinculo").andExpect {
            status { isForbidden() }
            jsonPath("$.code") { value("GOOGLE_EMAIL_NOT_VERIFIED") }
        }
        assertEquals(0, count("core.user_identity", existing.user.id))
    }

    @Test
    fun `verified email of a password account links the identity and keeps the password`() {
        val existing = signupAndLogin()
        val sub = newSub()
        accept("tok", GoogleIdentity(sub, existing.user.email.uppercase(), true, "Outro", "Nome", null))

        val linked = google("tok").andExpect {
            status { isOk() }
            jsonPath("$.newUser") { value(false) }
        }.auth()

        assertEquals(existing.user.id, linked.user.id)
        assertTrue(linked.user.hasPassword)
        assertEquals("Session", linked.user.firstName)
        assertEquals(1, count("core.user_identity", existing.user.id))
        assertNotNull(jdbc.queryForObject("select email_verified_at from core.users where users_id = ?", OffsetDateTime::class.java, existing.user.id))
        signin(existing.user.email, "teste1234").andExpect { status { isOk() } }
    }

    @Test
    fun `same email linked to another google account gets 409`() {
        val existing = signupAndLogin()
        accept("a", GoogleIdentity(newSub(), existing.user.email, true, null, null, null))
        google("a").andExpect { status { isOk() } }
        accept("b", GoogleIdentity(newSub(), existing.user.email, true, null, null, null))
        google("b").andExpect {
            status { isConflict() }
            jsonPath("$.code") { value("GOOGLE_IDENTITY_CONFLICT") }
        }
        assertEquals(1, count("core.user_identity", existing.user.id))
    }

    @Test
    fun `repeating the login is idempotent and updates last_login_at`() {
        val email = newEmail()
        accept("tok", GoogleIdentity(newSub(), email, true, "Maya", "Rendell", null))
        val first = google("tok").andExpect { status { isCreated() } }.auth()
        val before = lastLogin(first.user.id)

        val second = google("tok").andExpect {
            status { isOk() }
            jsonPath("$.newUser") { value(false) }
        }.auth()

        assertEquals(first.user.id, second.user.id)
        assertNotEquals(first.refreshToken, second.refreshToken)
        assertEquals(1, count("core.user_identity", first.user.id))
        assertEquals(1, count("core.notification_preference", first.user.id))
        assertEquals(1, jdbc.queryForObject("select count(*) from core.users where email = ?", Int::class.java, email))
        assertTrue(lastLogin(first.user.id).isAfter(before))
    }

    @Test
    fun `simultaneous first logins of the same google account create a single user`() {
        val email = newEmail()
        accept("tok", GoogleIdentity(newSub(), email, true, "Maya", "Rendell", null))
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val calls = List(2) {
                pool.submit<Int> {
                    start.await()
                    google("tok").andReturn().response.status
                }
            }
            start.countDown()
            val statuses = calls.map { it.get(30, TimeUnit.SECONDS) }.sorted()
            assertEquals(listOf(200, 201), statuses)
        } finally {
            pool.shutdownNow()
            jdbc.queryForList("select users_id from core.users where email = ?", Int::class.java, email).forEach { it?.let(googleUserIds::add) }
        }
        val usersId = requireNotNull(jdbc.queryForObject("select users_id from core.users where email = ?", Int::class.java, email))
        assertEquals(1, count("core.user_identity", usersId))
        assertEquals(1, count("core.notification_preference", usersId))
    }

    @Test
    fun `google refresh token rotates through auth refresh`() {
        accept("tok", GoogleIdentity(newSub(), newEmail(), true, "Maya", "Rendell", null))
        val login = google("tok").andExpect { status { isCreated() } }.auth()
        val renewed = refresh(login.refreshToken).andExpect { status { isOk() } }.andReturn()
        val body = objectMapper.readValue(renewed.response.contentAsString, AuthResponse::class.java)
        assertEquals(login.user.id, body.user.id)
        assertFalse(body.user.hasPassword)
        assertFalse(body.newUser)
    }

    @Test
    fun `google only account cannot sign in by password until it creates one`() {
        val email = newEmail()
        accept("tok", GoogleIdentity(newSub(), email, true, "Maya", "Rendell", null))
        google("tok").andExpect { status { isCreated() } }.auth()

        signin(email, "qualquer123").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("ACCOUNT_USES_GOOGLE") }
            jsonPath("$.message") { value("Esta conta usa o login com Google. Entre com o Google ou use \"Esqueci minha senha\" para criar uma senha.") }
        }
        signin("nao-existe-${UUID.randomUUID()}@example.com", "qualquer123").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_CREDENTIALS") }
        }

        mockMvc.post("/password/forgot") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(ForgotPasswordRequest(email))
        }.andExpect { status { isAccepted() } }
        val code = requireNotNull(Regex("\\d{6}").find(requireNotNull((mailer as LogMailer).last).text)).value
        mockMvc.post("/password/reset") {
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(ResetPasswordRequest(email, code, "nova1234", "nova1234"))
        }.andExpect { status { isNoContent() } }

        val logged = signin(email, "nova1234").andExpect {
            status { isOk() }
            jsonPath("$.user.hasPassword") { value(true) }
        }.auth()
        assertEquals(1, count("core.user_identity", logged.user.id))
    }

    @Test
    fun `delete without a password requires the account email and cascades to user_identity`() {
        val email = newEmail()
        accept("tok", GoogleIdentity(newSub(), email, true, "Maya", "Rendell", null))
        val login = google("tok").andExpect { status { isCreated() } }.auth()
        val bearer = "Bearer ${login.token}"

        listOf(DeleteAccountRequest(), DeleteAccountRequest(email = "outro@example.com"), DeleteAccountRequest(password = "teste1234")).forEach { body ->
            mockMvc.delete("/me") {
                header("Authorization", bearer)
                contentType = MediaType.APPLICATION_JSON
                content = objectMapper.writeValueAsString(body)
            }.andExpect {
                status { isBadRequest() }
                jsonPath("$.code") { value("BUSINESS_RULE") }
                jsonPath("$.message") { value("O e-mail digitado não confere com o da conta") }
            }
        }
        assertEquals(1, count("core.users", login.user.id, "users_id"))

        mockMvc.delete("/me") {
            header("Authorization", bearer)
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(DeleteAccountRequest(email = "  ${email.uppercase()} "))
        }.andExpect { status { isNoContent() } }

        val tables = jdbc.queryForList(
            "select table_schema || '.' || table_name from information_schema.columns where table_schema in ('core', 'discovery') and column_name = 'users_id'",
            String::class.java
        ).filterNotNull()
        assertTrue("core.user_identity" in tables)
        tables.forEach { assertEquals(0, count(it, login.user.id), "ainda há linhas em $it") }
        mockMvc.get("/me") { header("Authorization", bearer) }.andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `account with a password still requires the password to be deleted`() {
        val login = signupAndLogin()
        mockMvc.delete("/me") {
            header("Authorization", "Bearer ${login.token}")
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(DeleteAccountRequest(email = login.user.email))
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("VALIDATION_ERROR") }
            jsonPath("$.details.password") { exists() }
        }
        assertEquals(1, count("core.users", login.user.id, "users_id"))
    }

    @Test
    fun `google account without birth date goes through me, profile and the setup wizard`() {
        accept("tok", GoogleIdentity(newSub(), newEmail(), true, "Maya", null, null))
        val login = google("tok").andExpect { status { isCreated() } }.auth()
        val bearer = "Bearer ${login.token}"
        assertEquals("", login.user.lastName)

        mockMvc.get("/me") { header("Authorization", bearer) }.andExpect { status { isOk() } }
        mockMvc.get("/profile/personal") { header("Authorization", bearer) }.andExpect {
            status { isOk() }
            jsonPath("$.birthDate") { value(null) }
        }
        mockMvc.get("/profile") { header("Authorization", bearer) }.andExpect { status { isOk() } }
        mockMvc.get("/profile/setup") { header("Authorization", bearer) }.andExpect {
            status { isOk() }
            jsonPath("$.requirements.birthDate") { value(false) }
            jsonPath("$.missing") { value(org.hamcrest.Matchers.hasItem("Informar a data de nascimento")) }
            jsonPath("$.canComplete") { value(false) }
        }

        fillProfileExceptBirthDate(bearer)
        mockMvc.post("/profile/setup/complete") { header("Authorization", bearer) }.andExpect {
            status { isBadRequest() }
            jsonPath("$.message") { value(org.hamcrest.Matchers.containsString("Informar a data de nascimento")) }
        }

        mockMvc.post("/profile/personal") {
            header("Authorization", bearer)
            contentType = MediaType.APPLICATION_JSON
            content = """{"birthDate":"1990-05-10"}"""
        }.andExpect { status { isOk() } }
        mockMvc.get("/profile/setup") { header("Authorization", bearer) }.andExpect {
            jsonPath("$.requirements.birthDate") { value(true) }
            jsonPath("$.canComplete") { value(true) }
        }
        mockMvc.post("/profile/setup/complete") { header("Authorization", bearer) }.andExpect {
            status { isOk() }
            jsonPath("$.completed") { value(true) }
        }
        mockMvc.get("/me") { header("Authorization", bearer) }.andExpect {
            jsonPath("$.birthDate") { value("1990-05-10") }
        }
        mockMvc.get("/notifications/preferences") { header("Authorization", bearer) }.andExpect { status { isOk() } }
    }

    private fun fillProfileExceptBirthDate(bearer: String) {
        mockMvc.post("/profile/personal") {
            header("Authorization", bearer)
            contentType = MediaType.APPLICATION_JSON
            content = """{"objective":"Desenvolvedora backend com foco em Kotlin e APIs."}"""
        }.andExpect { status { isOk() } }
        mockMvc.post("/profile/experiences") {
            header("Authorization", bearer)
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(
                ExperienceRequest("Desenvolvedora Backend", "ACME", ExperienceType.EMPLOYMENT, null, LocalDate.of(2020, 1, 1), null, true)
            )
        }.andExpect { status { isCreated() } }
        listOf("Kotlin", "Java", "SQL").forEach { name ->
            val skillId = requireNotNull(jdbc.queryForObject("select skill_id from core.skill where skill_name = ?", Long::class.java, name))
            mockMvc.post("/profile/skills") {
                header("Authorization", bearer)
                contentType = MediaType.APPLICATION_JSON
                content = objectMapper.writeValueAsString(UserSkillRequest(skillId, SkillLevel.INTERMEDIATE, null))
            }.andExpect { status { isCreated() } }
        }
        mockMvc.put("/profile/preferences") {
            header("Authorization", bearer)
            contentType = MediaType.APPLICATION_JSON
            content = objectMapper.writeValueAsString(
                PreferencesRequest(preferredRoles = listOf("Desenvolvedora Backend"), preferredWorkMode = PreferredWorkMode.REMOTE)
            )
        }.andExpect { status { isOk() } }
    }

    private fun newEmail() = "google-${UUID.randomUUID()}@example.com"

    private fun newSub() = "sub-${UUID.randomUUID()}"

    private fun accept(token: String, identity: GoogleIdentity) {
        given(validator.verify(token)).willReturn(identity)
    }

    private fun google(token: String) = mockMvc.post("/auth/google") {
        contentType = MediaType.APPLICATION_JSON
        content = objectMapper.writeValueAsString(GoogleAuthRequest(token))
    }

    private fun signin(email: String, password: String) = mockMvc.post("/signin") {
        contentType = MediaType.APPLICATION_JSON
        content = objectMapper.writeValueAsString(SigninRequest(email, password))
    }

    private fun ResultActionsDsl.auth(): AuthResponse {
        val auth = objectMapper.readValue(andReturn().response.contentAsString, AuthResponse::class.java)
        googleUserIds.add(auth.user.id)
        return auth
    }

    private fun count(table: String, usersId: Int, column: String = "users_id"): Int =
        jdbc.queryForObject("select count(*) from $table where $column = ?", Int::class.java, usersId) ?: 0

    private fun lastLogin(usersId: Int): OffsetDateTime =
        requireNotNull(jdbc.queryForObject("select last_login_at from core.users where users_id = ?", OffsetDateTime::class.java, usersId))
}
