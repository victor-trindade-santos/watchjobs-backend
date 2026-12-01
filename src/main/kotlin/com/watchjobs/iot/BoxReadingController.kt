package com.watchjobs.iot

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.OffsetDateTime

data class BoxReadingResponse(
    val id: Long?,
    val dispositivo: String,
    val distanciaCm: Double,
    val preenchimentoPct: Double,
    val recebidoEm: OffsetDateTime
)

// Protegido pelo JWT (anyRequest().authenticated() no SecurityConfig).
@RestController
class BoxReadingController(private val service: BoxReadingService) {

    @GetMapping("/iot/readings")
    fun listar(@RequestParam(defaultValue = "20") limit: Int): ResponseEntity<List<BoxReadingResponse>> =
        ResponseEntity.ok(
            service.listarRecentes(limit).map {
                BoxReadingResponse(it.id, it.dispositivo, it.distanciaCm, it.preenchimentoPct, it.recebidoEm)
            }
        )
}
