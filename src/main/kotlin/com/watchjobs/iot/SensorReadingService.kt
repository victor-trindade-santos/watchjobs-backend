package com.watchjobs.iot

import org.slf4j.LoggerFactory
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import tools.jackson.databind.ObjectMapper

@Service
class SensorReadingService(
    private val repository: SensorReadingRepository,
    private val objectMapper: ObjectMapper
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // Recebe o JSON do ESP32, ex.: {"dispositivo":"watchjobs-AB12","temperatura":25.3,"umidade":60.1}.
    // Payload inválido é só registrado no log (retorna null): uma mensagem ruim não pode derrubar o listener.
    fun salvarPayload(payload: String): SensorReading? {
        val leitura = try {
            val json = objectMapper.readTree(payload)
            val dispositivo = json.path("dispositivo").asString("")
            if (dispositivo.isBlank() || !json.path("temperatura").isNumber || !json.path("umidade").isNumber) {
                null
            } else {
                SensorReading(
                    dispositivo = dispositivo,
                    temperatura = json.path("temperatura").asDouble(),
                    umidade = json.path("umidade").asDouble()
                )
            }
        } catch (e: Exception) {
            null
        }
        if (leitura == null) {
            log.warn("Payload MQTT de sensor ignorado: {}", payload.take(200))
            return null
        }
        return repository.save(leitura)
    }

    fun listarRecentes(limite: Int = 20): List<SensorReading> =
        repository.findAllByOrderByRecebidoEmDesc(PageRequest.of(0, limite.coerceIn(1, 100)))
}
