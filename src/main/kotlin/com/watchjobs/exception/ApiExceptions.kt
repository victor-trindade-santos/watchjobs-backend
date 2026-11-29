package com.watchjobs.exception

import org.springframework.http.HttpStatus

class NotFoundException(message: String) : RuntimeException(message)

class ConflictException(message: String) : RuntimeException(message)

class BusinessException(message: String) : RuntimeException(message)

class TooManyRequestsException(message: String) : RuntimeException(message)

class ServiceUnavailableException(message: String) : RuntimeException(message)

// Erro de autenticação com código próprio (ex.: INVALID_GOOGLE_TOKEN) e status definido por quem lança.
class AuthFlowException(
    val code: String,
    message: String,
    val status: HttpStatus,
    val details: Map<String, String?>? = null
) : RuntimeException(message)
