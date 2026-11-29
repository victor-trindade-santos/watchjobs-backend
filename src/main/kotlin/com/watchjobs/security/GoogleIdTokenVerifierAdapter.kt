package com.watchjobs.security

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.watchjobs.config.GoogleProperties
import com.watchjobs.exception.AuthFlowException
import com.watchjobs.exception.ServiceUnavailableException
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import java.io.IOException
import java.security.GeneralSecurityException

// Valida assinatura, aud (GOOGLE_CLIENT_IDS), iss e exp do ID token; as chaves públicas do Google ficam em cache no verificador.
@Component
class GoogleIdTokenVerifierAdapter(private val properties: GoogleProperties) : GoogleIdTokenValidator {
    private val verifier: GoogleIdTokenVerifier by lazy {
        GoogleIdTokenVerifier.Builder(NetHttpTransport(), JSON_FACTORY)
            .setAudience(properties.audiences())
            .build()
    }

    override fun verify(idToken: String): GoogleIdentity {
        if (properties.audiences().isEmpty()) throw unavailable()
        val parsed = try {
            GoogleIdToken.parse(JSON_FACTORY, idToken)
        } catch (_: IOException) {
            throw invalid()
        } catch (_: IllegalArgumentException) {
            throw invalid()
        }
        val verified = try {
            verifier.verify(parsed)
        } catch (_: IOException) {
            throw unavailable()
        } catch (_: GeneralSecurityException) {
            throw unavailable()
        }
        if (!verified) throw invalid()
        val payload = parsed.payload
        val sub = payload.subject?.takeIf { it.isNotBlank() } ?: throw invalid()
        val email = payload.email?.takeIf { it.isNotBlank() } ?: throw invalid()
        return GoogleIdentity(
            sub = sub,
            email = email,
            emailVerified = payload.emailVerified == true,
            givenName = payload["given_name"] as? String,
            familyName = payload["family_name"] as? String,
            name = payload["name"] as? String
        )
    }

    private fun invalid() = AuthFlowException("INVALID_GOOGLE_TOKEN", "Token do Google inválido ou expirado", HttpStatus.UNAUTHORIZED)

    private fun unavailable() = ServiceUnavailableException("Login com Google indisponível no momento")

    private companion object {
        val JSON_FACTORY: GsonFactory = GsonFactory.getDefaultInstance()
    }
}
