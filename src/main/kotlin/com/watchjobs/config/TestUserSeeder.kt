package com.watchjobs.config

import com.watchjobs.dto.request.SignupRequest
import com.watchjobs.repository.UserRepository
import com.watchjobs.service.AuthService
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.LocalDate

// Opcional, só para demonstração: SEED_TEST_USERS=true cria os usuários de teste do README (se ainda não existirem).
// Desligado por padrão; não use em produção, pois as senhas são públicas.
@Component
@Profile("!ingestion & !migrate")
@ConditionalOnProperty(name = ["app.seed.test-users"], havingValue = "true")
class TestUserSeeder(
    private val userRepository: UserRepository,
    private val authService: AuthService
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun run(args: ApplicationArguments) {
        log.warn("SEED_TEST_USERS=true: criando usuários de teste com senha pública (use só em desenvolvimento).")
        TEST_USERS.forEach { (firstName, lastName, email) ->
            if (userRepository.existsByEmailIgnoreCase(email)) return@forEach
            authService.signup(
                SignupRequest(
                    firstName = firstName,
                    lastName = lastName,
                    birthDate = LocalDate.of(2000, 1, 1),
                    email = email,
                    password = TEST_PASSWORD,
                    confirmPassword = TEST_PASSWORD
                )
            )
            log.info("Usuário de teste criado: {}", email)
        }
    }

    companion object {
        const val TEST_PASSWORD = "Teste1234"
        val TEST_USERS = listOf(
            Triple("Teste", "Frontend", "teste.frontend@example.com"),
            Triple("Teste", "IoT", "teste.iot@example.com")
        )
    }
}
