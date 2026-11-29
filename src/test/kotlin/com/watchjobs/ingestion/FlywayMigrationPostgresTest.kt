package com.watchjobs.ingestion

import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.sql.DriverManager
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Aplica todas as migrations num banco vazio (um banco novo criado só para o teste) e confere a V21 (login com Google).
class FlywayMigrationPostgresTest {
    private val baseUrl = System.getenv("DB_URL") ?: "jdbc:postgresql://localhost:5432/watchjobs"
    private val user = System.getenv("DB_USERNAME") ?: "watchjobs"
    private val password = System.getenv("DB_PASSWORD") ?: "watchjobs"

    private fun adminUrl() = baseUrl.substringBeforeLast("/") + "/postgres"
    private fun urlOf(db: String) = baseUrl.substringBeforeLast("/") + "/" + db.substringBefore('?')

    @Test
    fun `all migrations apply to an empty database and v21 relaxes the user columns for google accounts`() {
        val db = "wj_flyway_" + UUID.randomUUID().toString().replace("-", "").take(10)
        val created = runCatching {
            DriverManager.getConnection(adminUrl(), user, password).use { it.createStatement().execute("CREATE DATABASE $db") }
        }.isSuccess
        assumeTrue(created, "o usuário do teste não pode criar bancos")
        try {
            val result = Flyway.configure()
                .dataSource(urlOf(db), user, password)
                .locations("classpath:db/migration")
                .load()
                .migrate()
            assertTrue(result.success)

            DriverManager.getConnection(urlOf(db), user, password).use { c ->
                fun long(sql: String): Long = c.createStatement().use { s -> s.executeQuery(sql).use { it.next(); it.getLong(1) } }

                assertEquals(1L, long("SELECT count(*) FROM public.flyway_schema_history WHERE version = '21' AND success"))
                // V21: conta do Google nasce sem senha e sem data de nascimento; a identidade externa tem tabela própria.
                assertEquals(
                    2L,
                    long("SELECT count(*) FROM information_schema.columns WHERE table_schema = 'core' AND table_name = 'users' AND column_name IN ('password', 'birth_date') AND is_nullable = 'YES'")
                )
                assertEquals(1L, long("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'core' AND table_name = 'user_identity'"))
            }

            // Repetir não muda nada (repetíveis idempotentes).
            val again = Flyway.configure().dataSource(urlOf(db), user, password).locations("classpath:db/migration").load().migrate()
            assertEquals(0, again.migrationsExecuted)
        } finally {
            runCatching {
                DriverManager.getConnection(adminUrl(), user, password).use {
                    it.createStatement().execute("DROP DATABASE IF EXISTS $db WITH (FORCE)")
                }
            }
        }
    }
}
