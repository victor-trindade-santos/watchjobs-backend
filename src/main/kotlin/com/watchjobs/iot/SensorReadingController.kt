package com.watchjobs.iot

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.OffsetDateTime

data class SensorReadingResponse(
    val id: Long?,
    val dispositivo: String,
    val temperatura: Double,
    val umidade: Double,
    val recebidoEm: OffsetDateTime
)

// Protegido pelo JWT (anyRequest().authenticated() no SecurityConfig).
@RestController
class SensorReadingController(private val service: SensorReadingService) {

    @GetMapping("/iot/readings")
    fun listar(@RequestParam(defaultValue = "20") limit: Int): ResponseEntity<List<SensorReadingResponse>> =
        ResponseEntity.ok(
            service.listarRecentes(limit).map {
                SensorReadingResponse(it.id, it.dispositivo, it.temperatura, it.umidade, it.recebidoEm)
            }
        )
}
