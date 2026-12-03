package com.watchjobs.mapper

import com.watchjobs.dto.request.SavedJobRequest
import com.watchjobs.entity.User
import com.watchjobs.entity.enums.SavedJobStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SavedJobMapperTest {
    private val mapper = SavedJobMapper()
    private val user = User()

    private fun request(favorite: Boolean?) = SavedJobRequest(
        positionRole = "Dev Kotlin",
        organizationName = "ACME",
        status = SavedJobStatus.SAVED,
        favorite = favorite
    )

    @Test
    fun `favorite ausente na criacao vira false`() {
        assertFalse(mapper.toEntity(request(null), user).favorite)
    }

    @Test
    fun `favorite true na criacao aparece na resposta`() {
        val entity = mapper.toEntity(request(true), user).also { it.id = 1L }
        assertTrue(mapper.toResponse(entity).favorite)
    }

    @Test
    fun `update sem favorite mantem o valor e com favorite altera`() {
        val entity = mapper.toEntity(request(true), user)
        mapper.updateEntity(entity, request(null))
        assertEquals(true, entity.favorite)
        mapper.updateEntity(entity, request(false))
        assertEquals(false, entity.favorite)
    }
}
