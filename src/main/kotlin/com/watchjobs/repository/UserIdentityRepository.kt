package com.watchjobs.repository

import com.watchjobs.entity.UserIdentity
import org.springframework.data.jpa.repository.JpaRepository

interface UserIdentityRepository : JpaRepository<UserIdentity, Long> {
    fun findByProviderAndProviderSubject(provider: String, providerSubject: String): UserIdentity?

    fun existsByUserIdAndProvider(userId: Int, provider: String): Boolean
}
