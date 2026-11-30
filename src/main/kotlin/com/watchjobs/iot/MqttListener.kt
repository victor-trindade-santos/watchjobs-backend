package com.watchjobs.iot

import org.slf4j.LoggerFactory
import org.springframework.integration.annotation.ServiceActivator
import org.springframework.integration.mqtt.support.MqttHeaders
import org.springframework.messaging.handler.annotation.Header
import org.springframework.messaging.handler.annotation.Payload

// Decide o que fazer com cada mensagem MQTT, conforme o tópico em que chegou.
class MqttListener(
    private val service: SensorReadingService,
    private val topicSensor: String,
    private val topicBotao: String
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @ServiceActivator(inputChannel = "mqttInputChannel")
    fun onMessage(@Payload payload: String, @Header(MqttHeaders.RECEIVED_TOPIC) topic: String) {
        when (topic) {
            topicSensor -> service.salvarPayload(payload)
            topicBotao -> log.info("Botão do ESP32: {}", payload)
            else -> log.debug("Tópico MQTT ignorado: {}", topic)
        }
    }
}
