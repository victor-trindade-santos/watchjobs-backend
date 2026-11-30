package com.watchjobs.iot

import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository

interface SensorReadingRepository : JpaRepository<SensorReading, Long> {

    fun findAllByOrderByRecebidoEmDesc(pageable: Pageable): List<SensorReading>
}
