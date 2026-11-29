package com.watchjobs.service

import com.watchjobs.dto.request.DeleteAccountRequest
import com.watchjobs.dto.request.SigninRequest
import com.watchjobs.dto.request.SignupRequest
import com.watchjobs.dto.response.AuthResponse
import com.watchjobs.dto.response.UserResponse
import com.watchjobs.entity.User
import com.watchjobs.exception.AuthFlowException
import com.watchjobs.exception.BusinessException
import com.watchjobs.exception.ConflictException
import com.watchjobs.repository.UserRepository
import com.watchjobs.security.JwtUtil
import org.springframework.http.HttpStatus
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.BadCredentialsException
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.AuthenticationException
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime
import java.time.ZoneOffset
import com.watchjobs.mapper.UserMapper
import com.watchjobs.notification.NotificationService


@Service
class AuthService(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val authenticationManager: AuthenticationManager,
    private val jwtUtil: JwtUtil,
    private val userMapper: UserMapper,
    private val refreshTokenService: RefreshTokenService,
    private val notifications: NotificationService
) {
    @Transactional
    fun signup(request: SignupRequest): UserResponse {
        val email = request.email.trim().lowercase()
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ConflictException("Email já cadastrado")
        }
        if (request.password != request.confirmPassword) {
            throw BusinessException("A senha e a confirmação de senha não coincidem")
        }
        val user = userRepository.save(
            userMapper.toEntity(request, requireNotNull(passwordEncoder.encode(request.password)){
                "Não foi possível gerar o hash da senha"
            })
        )
        // F5-06: todo usuário nasce com nota mínima 70, avisos no app ligados e e-mail desligado.
        notifications.createDefaultPreference(requireNotNull(user.id))
        return userMapper.toResponse(user)
}    

@Transactional
    fun signin(request: SigninRequest): AuthResponse {
        val email = request.email.trim().lowercase()
        // Conta criada só pelo Google não tem senha: orienta em vez de dizer "senha inválida".
        val existing = userRepository.findByEmailIgnoreCase(email)
        if (existing != null && existing.password == null) {
            throw AuthFlowException(
                "ACCOUNT_USES_GOOGLE",
                "Esta conta usa o login com Google. Entre com o Google ou use \"Esqueci minha senha\" para criar uma senha.",
                HttpStatus.UNAUTHORIZED
            )
        }
        try {
           authenticationManager.authenticate(UsernamePasswordAuthenticationToken(email, request.password))  
        } catch (ex: AuthenticationException) {
            throw BadCredentialsException("E-mail ou senha inválidos")
        }
        val user = userRepository.findByEmailIgnoreCase(email)
            ?: throw BadCredentialsException("E-mail ou senha inválidos")
        user.lastLoginAt = OffsetDateTime.now(ZoneOffset.UTC)
        userRepository.save(user)
        val refresh = refreshTokenService.issue(user)
        return authResponse(user, refresh.value)
    }

    @Transactional(noRollbackFor = [BadCredentialsException::class])
    fun refresh(value: String): AuthResponse {
        val refresh = refreshTokenService.rotate(value)
        return authResponse(refresh.token.user, refresh.value)
    }

    @Transactional
    fun logout(user: User, value: String) {
        refreshTokenService.revoke(value, requireNotNull(user.id))
    }

    fun authResponse(user: User, refreshToken: String, newUser: Boolean = false): AuthResponse =
        AuthResponse(
            token = jwtUtil.generateToken(user),
            refreshToken = refreshToken,
            expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(jwtUtil.expirationMinutes),
            user = userMapper.toResponse(user),
            newUser = newUser
        )

    fun currentUser(user: User): UserResponse = userMapper.toResponse(user)

    @Transactional
    fun deleteAccount(user: User, request: DeleteAccountRequest) {
        val hash = user.password
        if (hash != null) {
            val password = request.password?.takeIf { it.isNotBlank() }
                ?: throw AuthFlowException(
                    "VALIDATION_ERROR", "Dados inválidos", HttpStatus.BAD_REQUEST,
                    mapOf("password" to "Senha é obrigatória")
                )
            if (!passwordEncoder.matches(password, hash)) {
                throw BadCredentialsException("Senha incorreta")
            }
        } else if (request.email?.trim()?.lowercase() != user.email.trim().lowercase()) {
            // Conta só do Google não tem senha: digitar o e-mail da conta confirma a exclusão.
            throw BusinessException("O e-mail digitado não confere com o da conta")
        }
        userRepository.delete(user)
    }
}