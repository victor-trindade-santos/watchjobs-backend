package com.watchjobs.iot

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.OffsetDateTime
import java.time.ZoneOffset

// Uma leitura da caixa de candidaturas (HC-SR04) publicada pelo ESP32 em watchjobs/fatec/caixa.
@Entity
@Table(name = "box_reading", schema = "core")
class BoxReading(
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    @field:Column(name = "box_reading_id")
    var id: Long? = null,

    @field:Column(name = "device", length = 40, nullable = false)
    var dispositivo: String = "",

    @field:Column(name = "distance_cm", nullable = false, columnDefinition = "numeric(6,1)")
    var distanciaCm: Double = 0.0,

    @field:Column(name = "fill_pct", nullable = false, columnDefinition = "numeric(4,1)")
    var preenchimentoPct: Double = 0.0,

    @field:Column(name = "received_at", nullable = false, columnDefinition = "timestamptz")
    var recebidoEm: OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC)
)
