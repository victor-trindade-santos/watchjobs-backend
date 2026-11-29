package com.watchjobs.security

data class GoogleIdentity(
    val sub: String,
    val email: String,
    val emailVerified: Boolean,
    val givenName: String?,
    val familyName: String?,
    val name: String?
)

interface GoogleIdTokenValidator {
    // Lança AuthFlowException (401 INVALID_GOOGLE_TOKEN) ou ServiceUnavailableException (503).
    fun verify(idToken: String): GoogleIdentity
}
