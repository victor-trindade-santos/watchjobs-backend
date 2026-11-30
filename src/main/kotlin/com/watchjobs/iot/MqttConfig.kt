package com.watchjobs.iot

import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.integration.channel.DirectChannel
import org.springframework.integration.mqtt.core.DefaultMqttPahoClientFactory
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter
import org.springframework.messaging.MessageChannel
import java.util.UUID

// Só liga com MQTT_ENABLED=true; por padrão (false) nenhuma conexão com o broker é aberta.
@Configuration
@ConditionalOnProperty(name = ["app.mqtt.enabled"], havingValue = "true")
class MqttConfig(
    @Value("\${app.mqtt.broker-url}") private val brokerUrl: String,
    @Value("\${app.mqtt.topic-sensor}") private val topicSensor: String,
    @Value("\${app.mqtt.topic-botao}") private val topicBotao: String
) {

    @Bean
    fun mqttInputChannel(): MessageChannel = DirectChannel()

    @Bean
    fun mqttClientFactory(): DefaultMqttPahoClientFactory {
        val options = MqttConnectOptions().apply {
            serverURIs = arrayOf(brokerUrl)
            isAutomaticReconnect = true
            isCleanSession = true
        }
        return DefaultMqttPahoClientFactory().apply { connectionOptions = options }
    }

    // Assina os tópicos e joga cada mensagem recebida no canal mqttInputChannel.
    @Bean
    fun mqttInbound(factory: DefaultMqttPahoClientFactory): MqttPahoMessageDrivenChannelAdapter =
        MqttPahoMessageDrivenChannelAdapter(
            "watchjobs-backend-" + UUID.randomUUID(), factory, topicSensor, topicBotao
        ).apply {
            setCompletionTimeout(5000)
            setQos(1)
            setOutputChannel(mqttInputChannel())
        }

    @Bean
    fun mqttListener(service: SensorReadingService) = MqttListener(service, topicSensor, topicBotao)

}
