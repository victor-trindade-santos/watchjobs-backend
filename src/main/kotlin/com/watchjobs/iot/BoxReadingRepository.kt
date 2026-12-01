package com.watchjobs.iot

import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository

interface BoxReadingRepository : JpaRepository<BoxReading, Long> {

    fun findAllByOrderByRecebidoEmDesc(pageable: Pageable): List<BoxReading>
}
