package com.watchjobs.service

import com.watchjobs.dto.response.AuthResponse
import com.watchjobs.entity.User
import com.watchjobs.entity.UserIdentity
import com.watchjobs.exception.AuthFlowException
import com.watchjobs.notification.NotificationService
import com.watchjobs.repository.UserIdentityRepository
import com.watchjobs.repository.UserRepository
import com.watchjobs.security.GoogleIdTokenValidator
import com.watchjobs.security.GoogleIdentity
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.OffsetDateTime
import java.time.ZoneOffset

data class GoogleAuthResult(val response: AuthResponse, val created: Boolean)

// Cadastro e login com ID token do Google: conta nova, vínculo por e-mail verificado ou login por identidade conhecida.
@Service
class GoogleAuthService(
    private val validator: GoogleIdTokenValidator,
    private val users: UserRepository,
    private val identities: UserIdentityRepository,
    private val refreshTokens: RefreshTokenService,
    private val notifications: NotificationService,
    private val authService: AuthService,
    private val transactions: TransactionTemplate
) {
    // Sem @Transactional: a validação chama a rede e, numa corrida de unicidade, a transação aborta e precisa ser refeita do zero.
    fun signIn(idToken: String): GoogleAuthResult {
        val identity = validator.verify(idToken)
        if (!identity.emailVerified) {
            throw AuthFlowException(
                "GOOGLE_EMAIL_NOT_VERIFIED",
                "O e-mail da conta Google não está verificado",
                HttpStatus.FORBIDDEN
            )
        }
        val email = identity.email.trim().lowercase()
        return try {
            attempt(identity, email)
        } catch (_: DataIntegrityViolationException) {
            attempt(identity, email)
        }
    }

    private fun attempt(identity: GoogleIdentity, email: String): GoogleAuthResult =
        requireNotNull(transactions.execute { process(identity, email) })

    private fun process(identity: GoogleIdentity, email: String): GoogleAuthResult {
        val now = OffsetDateTime.now(ZoneOffset.UTC)
        val known = identities.findByProviderAndProviderSubject(UserIdentity.GOOGLE, identity.sub)
        if (known != null) {
            val user = users.findById(known.userId).orElseThrow { IllegalStateException("Identidade Google sem usuário") }
            return login(user, now, created = false)
        }
        val existing = users.findByEmailIgnoreCase(email)
        if (existing != null) {
            val usersId = requireNotNull(existing.id)
            if (identities.existsByUserIdAndProvider(usersId, UserIdentity.GOOGLE)) {
                // Outra requisição do mesmo sub pode ter criado a conta entre a busca da identidade e a do e-mail.
                val racedIn = identities.findByProviderAndProviderSubject(UserIdentity.GOOGLE, identity.sub)
                if (racedIn != null && racedIn.userId == usersId) return login(existing, now, created = false)
                throw AuthFlowException(
                    "GOOGLE_IDENTITY_CONFLICT",
                    "Este e-mail já está vinculado a outra conta Google",
                    HttpStatus.CONFLICT
                )
            }
            identities.saveAndFlush(UserIdentity(userId = usersId, provider = UserIdentity.GOOGLE, providerSubject = identity.sub))
            if (existing.emailVerifiedAt == null) existing.emailVerifiedAt = now
            return login(existing, now, created = false)
        }
        val localPart = email.substringBefore('@')
        val user = users.saveAndFlush(
            User(
                firstName = (identity.givenName ?: identity.name).orEmpty().trim().ifEmpty { localPart }.take(MAX_FIRST_NAME),
                lastName = identity.familyName.orEmpty().trim().take(MAX_LAST_NAME),
                email = email,
                password = null,
                birthDate = null,
                emailVerifiedAt = now
            )
        )
        val usersId = requireNotNull(user.id)
        identities.saveAndFlush(UserIdentity(userId = usersId, provider = UserIdentity.GOOGLE, providerSubject = identity.sub))
        notifications.createDefaultPreference(usersId)
        return login(user, now, created = true)
    }

    private fun login(user: User, now: OffsetDateTime, created: Boolean): GoogleAuthResult {
        user.lastLoginAt = now
        users.save(user)
        val refresh = refreshTokens.issue(user)
        return GoogleAuthResult(authService.authResponse(user, refresh.value, newUser = created), created)
    }

    private companion object {
        const val MAX_FIRST_NAME = 60
        const val MAX_LAST_NAME = 80
    }
}
