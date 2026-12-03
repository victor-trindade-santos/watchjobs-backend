package com.watchjobs.config

import com.watchjobs.dto.request.SignupRequest
import com.watchjobs.repository.UserRepository
import com.watchjobs.service.AuthService
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.boot.DefaultApplicationArguments
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestUserSeederTest {

    // Dublês por Answer (sem matchers): o iot já existe; qualquer signup é só registrado.
    @Configuration
    @Import(TestUserSeeder::class)
    class Deps {
        @Bean
        fun userRepository(): UserRepository = mock(UserRepository::class.java) { inv ->
            inv.method.name == "existsByEmailIgnoreCase" && inv.arguments[0] == "teste.iot@example.com"
        }

        @Bean
        fun authService(): AuthService = mock(AuthService::class.java) { inv ->
            if (inv.method.name == "signup") SIGNUPS += inv.arguments[0] as SignupRequest
            null
        }
    }

    @Test
    fun `desligado por padrao nao cria o seeder`() {
        ApplicationContextRunner().withUserConfiguration(Deps::class.java)
            .run { ctx -> assertTrue(ctx.getBeansOfType(TestUserSeeder::class.java).isEmpty()) }
    }

    @Test
    fun `ligado cria so os usuarios de teste que ainda nao existem`() {
        SIGNUPS.clear()
        ApplicationContextRunner().withUserConfiguration(Deps::class.java)
            .withPropertyValues("app.seed.test-users=true")
            .run { ctx ->
                ctx.getBean(TestUserSeeder::class.java).run(DefaultApplicationArguments())

                assertEquals(listOf("teste.frontend@example.com"), SIGNUPS.map { it.email })
                assertEquals("Teste1234", SIGNUPS.single().password)
                assertEquals("Teste1234", SIGNUPS.single().confirmPassword)
            }
    }

    private companion object {
        val SIGNUPS = mutableListOf<SignupRequest>()
    }
}
