package com.watchjobs.iot

import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper

@Service
class BoxReadingService(
    private val repository: BoxReadingRepository,
    private val objectMapper: ObjectMapper
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // Recebe o JSON do ESP32, ex.: {"dispositivo":"watchjobs-AABBCCDDEEFF","distanciaCm":12.4,"preenchimentoPct":38.0}.
    // Payload inválido ou fora de faixa é só registrado no log (retorna null): uma mensagem ruim não derruba o listener.
    fun salvarPayload(payload: String): BoxReading? {
        val leitura = try {
            val json = objectMapper.readTree(payload)
            val dispositivo = json.path("dispositivo").asString("")
            val distanciaCm = json.path("distanciaCm").takeIf { it.isNumber }?.asDouble()
            val preenchimentoPct = json.path("preenchimentoPct").takeIf { it.isNumber }?.asDouble()
            if (dispositivo.isBlank() || dispositivo.length > 40 ||
                distanciaCm == null || distanciaCm !in 0.0..500.0 ||
                preenchimentoPct == null || preenchimentoPct !in 0.0..100.0
            ) {
                null
            } else {
                BoxReading(dispositivo = dispositivo, distanciaCm = distanciaCm, preenchimentoPct = preenchimentoPct)
            }
        } catch (e: Exception) {
            null
        }
        if (leitura == null) {
            log.warn("Payload MQTT da caixa ignorado: {}", payload.take(200))
            return null
        }
        return repository.save(leitura)
    }

    fun listarRecentes(limite: Int = 20): List<BoxReading> =
        repository.findAllByOrderByRecebidoEmDesc(PageRequest.of(0, limite.coerceIn(1, 100)))
}
