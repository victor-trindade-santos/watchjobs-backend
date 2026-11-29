package com.watchjobs.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.stereotype.Component

// Login com Google: Client IDs aceitos no "aud" do ID token (GOOGLE_CLIENT_IDS, separados por vírgula). Vazio = recurso desligado (503).
@Component
@ConfigurationProperties("app.google")
class GoogleProperties {
    var clientIds: List<String> = emptyList()

    fun audiences(): List<String> = clientIds.map { it.trim() }.filter { it.isNotEmpty() }
}
