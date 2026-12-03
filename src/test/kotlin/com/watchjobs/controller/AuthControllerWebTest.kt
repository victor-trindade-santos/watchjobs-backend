package com.watchjobs.controller

import com.watchjobs.config.SecurityConfig
import com.watchjobs.dto.request.SigninRequest
import com.watchjobs.dto.request.SignupRequest
import com.watchjobs.dto.response.AuthResponse
import com.watchjobs.dto.response.UserResponse
import com.watchjobs.entity.User
import com.watchjobs.exception.GlobalExceptionHandler
import com.watchjobs.security.AppUserDetails
import com.watchjobs.security.AppUserDetailsService
import com.watchjobs.security.JwtUtil
import com.watchjobs.service.AuthService
import com.watchjobs.service.GoogleAuthService
import com.watchjobs.service.PasswordResetService
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.BDDMockito.given
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import java.time.LocalDate
import java.time.OffsetDateTime
// Sobe só a camada web (controller + segurança + handler), sem banco.
@WebMvcTest(AuthController::class)
@Import(SecurityConfig::class, GlobalExceptionHandler::class, JwtUtil::class)
class AuthControllerWebTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var jwtUtil: JwtUtil

    @MockitoBean
    lateinit var authService: AuthService

    @MockitoBean
    lateinit var passwordResetService: PasswordResetService

    @MockitoBean
    lateinit var googleAuthService: GoogleAuthService

    @MockitoBean
    lateinit var appUserDetailsService: AppUserDetailsService

    @Test
    fun `signup invalido responde 400 com os erros de validacao`() {
        mockMvc.post("/signup") {
            contentType = MediaType.APPLICATION_JSON
            content = """
                {"firstName":"","lastName":"Silva","birthDate":"2999-01-01",
                 "email":"nao-e-email","password":"abc","confirmPassword":"abc"}
            """.trimIndent()
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("VALIDATION_ERROR") }
            jsonPath("$.details.firstName") { exists() }
            jsonPath("$.details.birthDate") { exists() }
            jsonPath("$.details.email") { exists() }
            jsonPath("$.details.password") { exists() }
        }
        verifyNoInteractions(authService)
    }

    @Test
    fun `signup com corpo vazio responde 400`() {
        mockMvc.post("/signup") {
            contentType = MediaType.APPLICATION_JSON
            content = "{}"
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("MALFORMED_REQUEST") }
        }
    }

    @Test
    fun `signup com JSON quebrado responde 400`() {
        mockMvc.post("/signup") {
            contentType = MediaType.APPLICATION_JSON
            content = """{"firstName":"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("MALFORMED_REQUEST") }
        }
    }

    @Test
    fun `signup valido responde 201`() {
        val request = SignupRequest(
            firstName = "Ana",
            lastName = "Silva",
            birthDate = LocalDate.of(1995, 5, 10),
            email = "ana@teste.com",
            password = "senha1234",
            confirmPassword = "senha1234"
        )
        given(authService.signup(request)).willReturn(
            UserResponse(1, "Ana", "Silva", "ana@teste.com", LocalDate.of(1995, 5, 10), true)
        )

        mockMvc.post("/signup") {
            contentType = MediaType.APPLICATION_JSON
            content = """
                {"firstName":"Ana","lastName":"Silva","birthDate":"1995-05-10",
                 "email":"ana@teste.com","password":"senha1234","confirmPassword":"senha1234"}
            """.trimIndent()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.email") { value("ana@teste.com") }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/register", "/signup"])
    fun `cadastro responde 201 nos dois caminhos, sem token e sem autenticacao`(path: String) {
        val request = SignupRequest(
            firstName = "Teste",
            lastName = "Frontend",
            birthDate = LocalDate.of(2000, 1, 1),
            email = "teste.frontend@example.com",
            password = "Teste1234",
            confirmPassword = "Teste1234"
        )
        given(authService.signup(request)).willReturn(
            UserResponse(7, "Teste", "Frontend", "teste.frontend@example.com", LocalDate.of(2000, 1, 1), true)
        )

        mockMvc.post(path) {
            contentType = MediaType.APPLICATION_JSON
            content = """
                {"firstName":"Teste","lastName":"Frontend","birthDate":"2000-01-01",
                 "email":"teste.frontend@example.com","password":"Teste1234","confirmPassword":"Teste1234"}
            """.trimIndent()
        }.andExpect {
            status { isCreated() }
            jsonPath("$.email") { value("teste.frontend@example.com") }
            jsonPath("$.token") { doesNotExist() }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/register", "/signup"])
    fun `cadastro com senha fraca responde 400 nos dois caminhos`(path: String) {
        mockMvc.post(path) {
            contentType = MediaType.APPLICATION_JSON
            content = """
                {"firstName":"Ana","lastName":"Silva","birthDate":"1995-05-10",
                 "email":"ana@teste.com","password":"somenteletras","confirmPassword":"somenteletras"}
            """.trimIndent()
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("VALIDATION_ERROR") }
            jsonPath("$.details.password") { exists() }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/login", "/signin"])
    fun `login valido responde 200 com o token nos dois caminhos`(path: String) {
        val user = UserResponse(7, "Teste", "Frontend", "teste.frontend@example.com", LocalDate.of(2000, 1, 1), true)
        given(authService.signin(SigninRequest("teste.frontend@example.com", "Teste1234"))).willReturn(
            AuthResponse(
                token = "jwt-de-teste",
                refreshToken = "refresh-de-teste",
                expiresAt = OffsetDateTime.now().plusMinutes(15),
                user = user
            )
        )

        mockMvc.post(path) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"teste.frontend@example.com","password":"Teste1234"}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.token") { value("jwt-de-teste") }
            jsonPath("$.tokenType") { value("Bearer") }
            jsonPath("$.refreshToken") { value("refresh-de-teste") }
            jsonPath("$.expiresAt") { exists() }
            jsonPath("$.user.email") { value("teste.frontend@example.com") }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/login", "/signin"])
    fun `login com senha errada responde 401 nos dois caminhos`(path: String) {
        given(authService.signin(SigninRequest("ana@teste.com", "errada123")))
            .willThrow(BadCredentialsException("E-mail ou senha inválidos"))

        mockMvc.post(path) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"ana@teste.com","password":"errada123"}"""
        }.andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("INVALID_CREDENTIALS") }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["/login", "/signin"])
    fun `login com corpo invalido responde 400 nos dois caminhos`(path: String) {
        mockMvc.post(path) {
            contentType = MediaType.APPLICATION_JSON
            content = """{"email":"nao-e-email","password":""}"""
        }.andExpect {
            status { isBadRequest() }
            jsonPath("$.code") { value("VALIDATION_ERROR") }
            jsonPath("$.details.email") { exists() }
            jsonPath("$.details.password") { exists() }
        }
        verifyNoInteractions(authService)
    }

    @Test
    fun `rota protegida sem token responde 401`() {
        mockMvc.get("/me").andExpect {
            status { isUnauthorized() }
            jsonPath("$.code") { value("UNAUTHORIZED") }
        }
    }

    @Test
    fun `rota protegida com token valido responde 200`() {
        val user = User(id = 1, firstName = "Ana", lastName = "Silva",
            birthDate = LocalDate.of(1995, 5, 10), email = "ana@teste.com", password = "hash")
        given(appUserDetailsService.loadUserByUsername("ana@teste.com")).willReturn(AppUserDetails(user))
        given(authService.currentUser(user)).willReturn(
            UserResponse(1, "Ana", "Silva", "ana@teste.com", LocalDate.of(1995, 5, 10), true)
        )

        mockMvc.get("/me") {
            header("Authorization", "Bearer ${jwtUtil.generateToken(user)}")
        }.andExpect {
            status { isOk() }
            jsonPath("$.email") { value("ana@teste.com") }
        }
    }
}
