package com.watchjobs.iot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import org.springframework.integration.channel.DirectChannel
import org.springframework.integration.mqtt.inbound.MqttPahoMessageDrivenChannelAdapter

// Garante o wiring do MQTT (o bug do @EnableIntegration ausente): o @ServiceActivator precisa
// virar assinante do canal. O broker não existe: o adapter só tenta reconectar em segundo plano.
class MqttConfigTest {

    @Configuration
    @Import(MqttConfig::class)
    class Deps {
        @Bean
        fun boxReadingService(): BoxReadingService = mock(BoxReadingService::class.java)
    }

    private val runner = ApplicationContextRunner().withUserConfiguration(Deps::class.java)

    @Test
    fun `desligado por padrao nao cria nenhum bean de MQTT`() {
        runner.run { ctx -> assertTrue(ctx.getBeansOfType(MqttListener::class.java).isEmpty()) }
    }

    @Test
    fun `ligado registra o listener como assinante do canal de entrada`() {
        runner.withPropertyValues(
            "app.mqtt.enabled=true",
            "app.mqtt.broker-url=tcp://localhost:1",
            "app.mqtt.topic-sensor=watchjobs/teste"
        ).run { ctx ->
            assertEquals(null, ctx.startupFailure)
            assertEquals(1, ctx.getBean("mqttInputChannel", DirectChannel::class.java).subscriberCount)
            ctx.getBean(MqttPahoMessageDrivenChannelAdapter::class.java).stop()
        }
    }
}
