package com.watchjobs.iot

import com.watchjobs.config.SecurityConfig
import com.watchjobs.entity.User
import com.watchjobs.exception.GlobalExceptionHandler
import com.watchjobs.security.AppUserDetails
import com.watchjobs.security.AppUserDetailsService
import com.watchjobs.security.JwtUtil
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.given
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import java.time.LocalDate
import java.time.OffsetDateTime

// Sobe só a camada web (controller + segurança + handler), sem banco.
@WebMvcTest(BoxReadingController::class)
@Import(SecurityConfig::class, GlobalExceptionHandler::class, JwtUtil::class)
class BoxReadingControllerWebTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var jwtUtil: JwtUtil

    @MockitoBean
    lateinit var service: BoxReadingService

    @MockitoBean
    lateinit var appUserDetailsService: AppUserDetailsService

    @Test
    fun `sem token responde 401`() {
        mockMvc.get("/iot/readings").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `com token lista as leituras recentes`() {
        val leitura = BoxReading(
            dispositivo = "watchjobs-AABBCCDDEEFF",
            distanciaCm = 12.4,
            preenchimentoPct = 38.0,
            recebidoEm = OffsetDateTime.parse("2026-05-01T12:00:00Z")
        )
        val user = User(id = 1, firstName = "Ana", lastName = "Silva",
            birthDate = LocalDate.of(1995, 5, 10), email = "ana@teste.com", password = "hash")
        given(appUserDetailsService.loadUserByUsername("ana@teste.com")).willReturn(AppUserDetails(user))
        given(service.listarRecentes(5)).willReturn(listOf(leitura))

        mockMvc.get("/iot/readings?limit=5") {
            header("Authorization", "Bearer ${jwtUtil.generateToken(user)}")
        }.andExpect {
            status { isOk() }
            jsonPath("$[0].dispositivo") { value("watchjobs-AABBCCDDEEFF") }
            jsonPath("$[0].distanciaCm") { value(12.4) }
            jsonPath("$[0].preenchimentoPct") { value(38.0) }
        }
        verify(service).listarRecentes(5)
    }

}
