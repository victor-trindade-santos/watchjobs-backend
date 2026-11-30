package com.watchjobs.iot

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.OffsetDateTime
import java.time.ZoneOffset

// Uma leitura publicada pelo ESP32 em watchjobs/fatec/sensor.
@Entity
@Table(name = "sensor_reading", schema = "core")
class SensorReading(
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    @field:Column(name = "sensor_reading_id")
    var id: Long? = null,

    @field:Column(name = "device", length = 100, nullable = false)
    var dispositivo: String = "",

    @field:Column(name = "temperature", nullable = false, columnDefinition = "numeric(5,2)")
    var temperatura: Double = 0.0,

    @field:Column(name = "humidity", nullable = false, columnDefinition = "numeric(5,2)")
    var umidade: Double = 0.0,

    @field:Column(name = "received_at", nullable = false, columnDefinition = "timestamptz")
    var recebidoEm: OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC)
)
