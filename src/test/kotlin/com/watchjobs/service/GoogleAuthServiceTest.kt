package com.watchjobs.service

import com.watchjobs.dto.response.AuthResponse
import com.watchjobs.dto.response.UserResponse
import com.watchjobs.entity.RefreshToken
import com.watchjobs.entity.User
import com.watchjobs.entity.UserIdentity
import com.watchjobs.exception.AuthFlowException
import com.watchjobs.notification.NotificationService
import com.watchjobs.repository.UserIdentityRepository
import com.watchjobs.repository.UserRepository
import com.watchjobs.security.GoogleIdTokenValidator
import com.watchjobs.security.GoogleIdentity
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers
import org.mockito.BDDMockito.given
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.TransactionStatus
import org.springframework.transaction.support.SimpleTransactionStatus
import org.springframework.transaction.support.TransactionTemplate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Optional
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleAuthServiceTest {
    private val validator = mock(GoogleIdTokenValidator::class.java)
    private val users = mock(UserRepository::class.java)
    private val identities = mock(UserIdentityRepository::class.java)
    private val refreshTokens = mock(RefreshTokenService::class.java)
    private val notifications = mock(NotificationService::class.java)
    private val authService = mock(AuthService::class.java)
    private val transactions = TransactionTemplate(object : PlatformTransactionManager {
        override fun getTransaction(definition: TransactionDefinition?): TransactionStatus = SimpleTransactionStatus()
        override fun commit(status: TransactionStatus) {}
        override fun rollback(status: TransactionStatus) {}
    })
    private val service = GoogleAuthService(validator, users, identities, refreshTokens, notifications, authService, transactions)

    private val sub = "sub-123"
    private val google = GoogleIdentity(sub, "Maya@Gmail.com", true, "Maya", "Rendell", "Maya Rendell")

    init {
        given(validator.verify("tok")).willReturn(google)
        given(refreshTokens.issue(anyK())).willAnswer {
            IssuedRefreshToken(
                "refresh-value",
                RefreshToken(user = it.getArgument(0), tokenHash = "h", familyId = UUID.randomUUID(), expiresAt = OffsetDateTime.now())
            )
        }
        given(authService.authResponse(anyK(), anyK(), ArgumentMatchers.anyBoolean())).willAnswer {
            val user = it.getArgument<User>(0)
            AuthResponse(
                token = "jwt",
                refreshToken = it.getArgument(1),
                expiresAt = OffsetDateTime.now(ZoneOffset.UTC),
                user = UserResponse(user.id!!, user.firstName, user.lastName, user.email, user.birthDate, user.password != null),
                newUser = it.getArgument(2)
            )
        }
        stubSave()
        given(users.save(anyK<User>())).willAnswer { it.getArgument<User>(0) }
        given(identities.saveAndFlush(anyK<UserIdentity>())).willAnswer { it.getArgument<UserIdentity>(0) }
    }

    private fun stubSave() {
        given(users.saveAndFlush(anyK<User>())).willAnswer {
            it.getArgument<User>(0).also { u -> if (u.id == null) u.id = 9 }
        }
    }

    @Test
    fun `known sub logs in without creating anything and refreshes last login`() {
        val user = User(id = 5, firstName = "Maya", lastName = "R", email = "maya@gmail.com", password = "hash")
        given(identities.findByProviderAndProviderSubject("GOOGLE", sub)).willReturn(UserIdentity(userId = 5, provider = "GOOGLE", providerSubject = sub))
        given(users.findById(5)).willReturn(Optional.of(user))

        val result = service.signIn("tok")

        assertFalse(result.created)
        assertFalse(result.response.newUser)
        assertEquals(5, result.response.user.id)
        assertNotNull(user.lastLoginAt)
        verify(identities, never()).saveAndFlush(anyK<UserIdentity>())
        verify(users, never()).saveAndFlush(anyK<User>())
        verifyNoInteractions(notifications)
    }

    @Test
    fun `existing email gets the identity linked and keeps its password`() {
        val user = User(id = 5, firstName = "Ana", lastName = "S", email = "maya@gmail.com", password = "hash")
        given(users.findByEmailIgnoreCase("maya@gmail.com")).willReturn(user)
        given(identities.existsByUserIdAndProvider(5, "GOOGLE")).willReturn(false)

        val result = service.signIn("tok")

        assertFalse(result.created)
        assertEquals("hash", user.password)
        assertNotNull(user.emailVerifiedAt)
        val captor = ArgumentCaptor.forClass(UserIdentity::class.java)
        verify(identities).saveAndFlush(capt(captor))
        assertEquals(5, captor.value.userId)
        assertEquals(sub, captor.value.providerSubject)
        verify(users, never()).saveAndFlush(anyK<User>())
    }

    @Test
    fun `existing email already linked to another google account is a conflict`() {
        given(users.findByEmailIgnoreCase("maya@gmail.com")).willReturn(User(id = 5, email = "maya@gmail.com", password = "hash"))
        given(identities.existsByUserIdAndProvider(5, "GOOGLE")).willReturn(true)

        val ex = assertFailsWith<AuthFlowException> { service.signIn("tok") }

        assertEquals("GOOGLE_IDENTITY_CONFLICT", ex.code)
        assertEquals(HttpStatus.CONFLICT, ex.status)
        verify(identities, never()).saveAndFlush(anyK<UserIdentity>())
    }

    @Test
    fun `unknown email creates a verified account without password or birth date`() {
        val result = service.signIn("tok")

        assertTrue(result.created)
        assertTrue(result.response.newUser)
        val captor = ArgumentCaptor.forClass(User::class.java)
        verify(users).saveAndFlush(capt(captor))
        val created = captor.value
        assertEquals("Maya", created.firstName)
        assertEquals("Rendell", created.lastName)
        assertEquals("maya@gmail.com", created.email)
        assertNull(created.password)
        assertNull(created.birthDate)
        assertNotNull(created.emailVerifiedAt)
        assertNotNull(created.lastLoginAt)
        verify(identities).saveAndFlush(anyK<UserIdentity>())
        verify(notifications).createDefaultPreference(9)
    }

    @Test
    fun `missing names fall back to the email local part, an empty last name and the column limits`() {
        given(validator.verify("sem-nome")).willReturn(GoogleIdentity("s2", "joao.silva@gmail.com", true, null, null, null))
        given(validator.verify("longo")).willReturn(GoogleIdentity("s3", "x@gmail.com", true, "A".repeat(100), "B".repeat(100), null))
        service.signIn("sem-nome")
        service.signIn("longo")

        val captor = ArgumentCaptor.forClass(User::class.java)
        verify(users, times(2)).saveAndFlush(capt(captor))
        assertEquals("joao.silva", captor.allValues[0].firstName)
        assertEquals("", captor.allValues[0].lastName)
        assertEquals(60, captor.allValues[1].firstName.length)
        assertEquals(80, captor.allValues[1].lastName.length)
    }

    @Test
    fun `unverified email is rejected before touching the database`() {
        given(validator.verify("nv")).willReturn(google.copy(emailVerified = false))

        val ex = assertFailsWith<AuthFlowException> { service.signIn("nv") }

        assertEquals("GOOGLE_EMAIL_NOT_VERIFIED", ex.code)
        assertEquals(HttpStatus.FORBIDDEN, ex.status)
        verifyNoInteractions(users, identities, refreshTokens)
    }

    @Test
    fun `a uniqueness race on create is retried once and ends in a login`() {
        val winner = User(id = 7, firstName = "Maya", email = "maya@gmail.com")
        given(identities.findByProviderAndProviderSubject("GOOGLE", sub))
            .willReturn(null, UserIdentity(userId = 7, provider = "GOOGLE", providerSubject = sub))
        doThrow(DataIntegrityViolationException("uq_users_email_lower")).`when`(users).saveAndFlush(anyK<User>())
        given(users.findById(7)).willReturn(Optional.of(winner))

        val result = service.signIn("tok")

        assertFalse(result.created)
        assertEquals(7, result.response.user.id)
        verify(users, times(1)).saveAndFlush(anyK<User>())
    }

    @Test
    fun `a second uniqueness failure is not swallowed`() {
        doThrow(DataIntegrityViolationException("uq_users_email_lower")).`when`(users).saveAndFlush(anyK<User>())

        assertFailsWith<DataIntegrityViolationException> { service.signIn("tok") }
        verify(users, times(2)).saveAndFlush(anyK<User>())
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> capt(captor: ArgumentCaptor<T>): T {
        captor.capture()
        return null as T
    }

    // Mockito devolve null nos matchers; o cast evita o NPE do Kotlin em parâmetros não nulos.
    @Suppress("UNCHECKED_CAST")
    private fun <T> anyK(): T {
        ArgumentMatchers.any<T>()
        return null as T
    }
}
