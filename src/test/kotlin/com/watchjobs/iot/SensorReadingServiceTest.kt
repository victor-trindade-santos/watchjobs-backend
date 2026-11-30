package com.watchjobs.iot

import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.ArgumentMatchers.any
import tools.jackson.databind.json.JsonMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SensorReadingServiceTest {

    private val repository = mock(SensorReadingRepository::class.java)
    private val service = SensorReadingService(repository, JsonMapper())

    @Test
    fun `salva payload JSON valido do sensor`() {
        `when`(repository.save(anyLeitura())).thenAnswer { it.arguments[0] }

        val leitura = service.salvarPayload("""{"dispositivo":"watchjobs-AB12","temperatura":25.3,"umidade":60.1}""")

        assertNotNull(leitura)
        assertEquals("watchjobs-AB12", leitura.dispositivo)
        assertEquals(25.3, leitura.temperatura)
        assertEquals(60.1, leitura.umidade)
    }

    @Test
    fun `ignora payload invalido sem salvar`() {
        assertNull(service.salvarPayload("isto nao e json"))
        assertNull(service.salvarPayload("""{"dispositivo":"x","temperatura":"quente"}"""))

        verify(repository, never()).save(anyLeitura())
    }

    private fun anyLeitura(): SensorReading = any(SensorReading::class.java) ?: SensorReading()
}
