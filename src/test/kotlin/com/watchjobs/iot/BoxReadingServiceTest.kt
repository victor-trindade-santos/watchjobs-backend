package com.watchjobs.iot

import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import tools.jackson.databind.json.JsonMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BoxReadingServiceTest {

    private val repository = mock(BoxReadingRepository::class.java)
    private val service = BoxReadingService(repository, JsonMapper())

    @Test
    fun `salva payload JSON valido da caixa`() {
        `when`(repository.save(anyLeitura())).thenAnswer { it.arguments[0] }

        val leitura = service.salvarPayload(
            """{"dispositivo":"watchjobs-AABBCCDDEEFF","distanciaCm":12.4,"preenchimentoPct":38.0}"""
        )

        assertNotNull(leitura)
        assertEquals("watchjobs-AABBCCDDEEFF", leitura.dispositivo)
        assertEquals(12.4, leitura.distanciaCm)
        assertEquals(38.0, leitura.preenchimentoPct)
    }

    @Test
    fun `ignora JSON invalido ou incompleto`() {
        assertNull(service.salvarPayload("isto nao e json"))
        assertNull(service.salvarPayload("""{"dispositivo":"x","distanciaCm":"longe","preenchimentoPct":10}"""))
        assertNull(service.salvarPayload("""{"dispositivo":"x","distanciaCm":10}"""))

        verify(repository, never()).save(anyLeitura())
    }

    @Test
    fun `ignora valores fora de faixa e dispositivo invalido`() {
        assertNull(service.salvarPayload("""{"dispositivo":"x","distanciaCm":501,"preenchimentoPct":10}"""))
        assertNull(service.salvarPayload("""{"dispositivo":"x","distanciaCm":-1,"preenchimentoPct":10}"""))
        assertNull(service.salvarPayload("""{"dispositivo":"x","distanciaCm":10,"preenchimentoPct":100.1}"""))
        assertNull(service.salvarPayload("""{"dispositivo":"","distanciaCm":10,"preenchimentoPct":10}"""))
        assertNull(service.salvarPayload("""{"dispositivo":"${"a".repeat(41)}","distanciaCm":10,"preenchimentoPct":10}"""))

        verify(repository, never()).save(anyLeitura())
    }

    private fun anyLeitura(): BoxReading = any(BoxReading::class.java) ?: BoxReading()
}
