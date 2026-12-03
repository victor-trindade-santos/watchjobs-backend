package com.watchjobs.controller

import com.watchjobs.dto.request.DeleteAccountRequest
import com.watchjobs.dto.request.ForgotPasswordRequest
import com.watchjobs.dto.request.GoogleAuthRequest
import com.watchjobs.dto.request.LogoutRequest
import com.watchjobs.dto.request.RefreshRequest
import com.watchjobs.dto.request.ResetPasswordRequest
import com.watchjobs.dto.request.SigninRequest
import com.watchjobs.dto.request.SignupRequest
import com.watchjobs.dto.response.AuthResponse
import com.watchjobs.dto.response.UserResponse
import com.watchjobs.security.AppUserDetails
import com.watchjobs.service.AuthService
import com.watchjobs.service.GoogleAuthService
import com.watchjobs.service.PasswordResetService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController

@RestController
@Tag(name = "Autenticação", description = "Cadastro (/register), login (/login) com JWT, renovação, logout e conta")
class AuthController(
    private val authService: AuthService,
    private val googleAuthService: GoogleAuthService,
    private val passwordResetService: PasswordResetService
) {
    // /register e /signup são o mesmo cadastro; /login e /signin são o mesmo login (aliases).
    @Operation(
        summary = "Cadastra um usuário (alias: /signup)",
        description = "Cria a conta com a senha em BCrypt e devolve o usuário, sem token. Faça o login em /login."
    )
    @ApiResponses(
        ApiResponse(responseCode = "201", description = "Usuário criado"),
        ApiResponse(responseCode = "400", description = "Dados inválidos (Bean Validation) ou senha e confirmação diferentes"),
        ApiResponse(responseCode = "409", description = "E-mail já cadastrado")
    )
    @PostMapping("/register", "/signup")
    fun register(@Valid @RequestBody request: SignupRequest): ResponseEntity<UserResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(authService.signup(request))

    @Operation(
        summary = "Autentica e gera o token JWT (alias: /signin)",
        description = "Valida e-mail e senha pelo Spring Security (AuthenticationManager) e devolve " +
            "{ token, tokenType, expiresAt, user, refreshToken }. Use o token em Authorization: Bearer."
    )
    @ApiResponses(
        ApiResponse(responseCode = "200", description = "Autenticado"),
        ApiResponse(responseCode = "400", description = "Dados inválidos"),
        ApiResponse(responseCode = "401", description = "E-mail ou senha inválidos")
    )
    @PostMapping("/login", "/signin")
    fun login(@Valid @RequestBody request: SigninRequest): AuthResponse = authService.signin(request)

    @PostMapping("/auth/google")
    fun google(@Valid @RequestBody request: GoogleAuthRequest): ResponseEntity<AuthResponse> {
        val result = googleAuthService.signIn(request.idToken)
        return ResponseEntity.status(if (result.created) HttpStatus.CREATED else HttpStatus.OK).body(result.response)
    }

    @PostMapping("/auth/refresh")
    fun refresh(@Valid @RequestBody request: RefreshRequest): AuthResponse =
        authService.refresh(request.refreshToken)

    @PostMapping("/auth/logout")
    fun logout(
        @Valid @RequestBody request: LogoutRequest,
        authentication: Authentication
    ): ResponseEntity<Void> {
        val principal = authentication.principal as AppUserDetails
        authService.logout(principal.user, request.refreshToken)
        return ResponseEntity.noContent().build()
    }
    
    @GetMapping("/me")
    fun me(authentication: Authentication): UserResponse {
        val principal = authentication.principal as AppUserDetails
        return authService.currentUser(principal.user)
    }

    @PostMapping("/password/forgot")
    fun forgotPassword(@Valid @RequestBody request: ForgotPasswordRequest): ResponseEntity<Void> {
        passwordResetService.forgot(request.email)
        return ResponseEntity.accepted().build()
    }

    @PostMapping("/password/reset")
    fun resetPassword(@Valid @RequestBody request: ResetPasswordRequest): ResponseEntity<Void> {
        passwordResetService.reset(request.email, request.code, request.newPassword, request.confirmPassword)
        return ResponseEntity.noContent().build()
    }

    @DeleteMapping("/me")
    fun deleteMe(
        @Valid @RequestBody request: DeleteAccountRequest,
        authentication: Authentication
    ): ResponseEntity<Void> {
        val principal = authentication.principal as AppUserDetails
        authService.deleteAccount(principal.user, request)
        return ResponseEntity.noContent().build()
    }
}   