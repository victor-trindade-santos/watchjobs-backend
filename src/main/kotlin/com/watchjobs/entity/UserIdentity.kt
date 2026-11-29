package com.watchjobs.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.OffsetDateTime
import java.time.ZoneOffset

@Entity
@Table(name = "user_identity", schema = "core")
class UserIdentity(
    @field:Id
    @field:GeneratedValue(strategy = GenerationType.IDENTITY)
    @field:Column(name = "user_identity_id")
    var id: Long? = null,

    @field:Column(name = "users_id", nullable = false)
    var userId: Int,

    @field:Column(name = "provider", length = 20, nullable = false)
    var provider: String,

    @field:Column(name = "provider_subject", length = 255, nullable = false)
    var providerSubject: String,

    @field:Column(name = "created_at", nullable = false)
    var createdAt: OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC)
) {
    companion object {
        const val GOOGLE = "GOOGLE"
    }
}
