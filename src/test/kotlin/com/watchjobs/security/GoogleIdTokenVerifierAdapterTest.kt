package com.watchjobs.security

import com.watchjobs.config.GoogleProperties
import com.watchjobs.exception.AuthFlowException
import com.watchjobs.exception.GlobalExceptionHandler
import com.watchjobs.exception.ServiceUnavailableException
import com.watchjobs.profile.SetupRequirements
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleIdTokenVerifierAdapterTest {
    private fun adapter(vararg ids: String) =
        GoogleIdTokenVerifierAdapter(GoogleProperties().apply { clientIds = ids.toList() })

    @Test
    fun `without client ids the feature is unavailable`() {
        assertFailsWith<ServiceUnavailableException> { adapter().verify("qualquer") }
        assertFailsWith<ServiceUnavailableException> { adapter(" ", "").verify("qualquer") }
    }

    @Test
    fun `a malformed token is rejected as invalid without any network call`() {
        val ex = assertFailsWith<AuthFlowException> { adapter("id.apps.googleusercontent.com").verify("isto-nao-e-um-jwt") }

        assertEquals("INVALID_GOOGLE_TOKEN", ex.code)
        assertEquals(HttpStatus.UNAUTHORIZED, ex.status)
    }

    @Test
    fun `client ids are trimmed and blanks dropped`() {
        val props = GoogleProperties().apply { clientIds = listOf(" a ", "", "b") }

        assertEquals(listOf("a", "b"), props.audiences())
    }

    @Test
    fun `auth flow errors keep code, status and details in the response body`() {
        val response = GlobalExceptionHandler().handleAuthFlow(
            AuthFlowException("GOOGLE_IDENTITY_CONFLICT", "conflito", HttpStatus.CONFLICT, mapOf("password" to "obrigatória"))
        )

        assertEquals(HttpStatus.CONFLICT, response.statusCode)
        assertEquals("GOOGLE_IDENTITY_CONFLICT", response.body!!.code)
        assertEquals("obrigatória", response.body!!.details!!["password"])
        assertNull(GlobalExceptionHandler().handleAuthFlow(AuthFlowException("X", "y", HttpStatus.FORBIDDEN)).body!!.details)
    }

    @Test
    fun `the setup wizard requires the birth date`() {
        val withoutBirthDate = SetupRequirements(summary = true, experiences = 1, skills = 3, preferencesConfirmed = true, birthDate = false)
        val withBirthDate = withoutBirthDate.copy(birthDate = true)

        assertFalse(withoutBirthDate.met)
        assertTrue(withBirthDate.met)
    }
}
