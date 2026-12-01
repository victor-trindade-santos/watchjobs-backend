package com.watchjobs.iot

import org.springframework.integration.annotation.ServiceActivator
import org.springframework.messaging.handler.annotation.Payload

// Recebe cada mensagem do tópico da caixa e entrega ao service.
class MqttListener(private val service: BoxReadingService) {

    @ServiceActivator(inputChannel = "mqttInputChannel")
    fun onMessage(@Payload payload: String) {
        service.salvarPayload(payload)
    }
}
