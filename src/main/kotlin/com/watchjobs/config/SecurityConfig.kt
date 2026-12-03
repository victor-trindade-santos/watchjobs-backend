package com.watchjobs.config

import com.watchjobs.security.AppUserDetailsService
import com.watchjobs.security.JwtAuthenticationFilter
import com.watchjobs.security.JwtUtil
import com.watchjobs.security.ProfileSetupGuardFilter
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpMethod
import org.springframework.security.authentication.AuthenticationManager
import org.springframework.security.authentication.dao.DaoAuthenticationProvider
import org.springframework.security.authentication.ProviderManager
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import jakarta.servlet.DispatcherType

@Configuration
class SecurityConfig(
    @Value("\${app.cors.allowed-origins}") private val allowedOrigins: String
) {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun authenticationManager(
        userDetailsService: UserDetailsService,
        passwordEncoder: PasswordEncoder
    ): AuthenticationManager {
        val provider = DaoAuthenticationProvider(userDetailsService)
        provider.setPasswordEncoder(passwordEncoder)
        return ProviderManager(provider)
    }
    
    @Bean
    fun jwtAuthenticationFilter(jwtUtil: JwtUtil, userDetailsService: AppUserDetailsService) =
        JwtAuthenticationFilter(jwtUtil, userDetailsService)
    
    @Bean
    fun jwtFilterRegistration(filter: JwtAuthenticationFilter): FilterRegistrationBean<JwtAuthenticationFilter> {
        val registration = FilterRegistrationBean(filter)
        registration.isEnabled = false 
        return registration
    }

    @Bean
    fun profileSetupGuardFilter(@Value("\${app.profile-setup.enforce:false}") enforce: Boolean) = ProfileSetupGuardFilter(enforce)

    @Bean
    fun profileSetupGuardRegistration(filter: ProfileSetupGuardFilter): FilterRegistrationBean<ProfileSetupGuardFilter> {
        val registration = FilterRegistrationBean(filter)
        registration.isEnabled = false
        return registration
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val config = CorsConfiguration()
        config.allowedOrigins = allowedOrigins.split(",").map { it.trim() }
        config.allowedMethods = listOf("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
        config.allowedHeaders = listOf("Authorization", "Content-Type")
        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", config)
        return source
    }

    // Nos perfis ingestion e migrate não há servidor web, então não existe HttpSecurity.
    @Bean
    @Profile("!ingestion & !migrate")
    fun securityFilterChain(
        http: HttpSecurity,
        jwtAuthenticationFilter: JwtAuthenticationFilter,
        profileSetupGuardFilter: ProfileSetupGuardFilter
    ): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .cors { }
            .authorizeHttpRequests {
                it.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                it.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                it.requestMatchers(HttpMethod.POST, "/login", "/register", "/signin", "/signup", "/auth/refresh", "/auth/google").permitAll()
                it.requestMatchers(HttpMethod.POST, "/password/forgot", "/password/reset").permitAll()
                // Lotes de parceiro: autenticados pela chave do parceiro (X-Partner-Key), validada no serviço.
                it.requestMatchers(HttpMethod.POST, "/partner-feed/*/batches").permitAll()
                it.requestMatchers(HttpMethod.GET, "/health", "/notifications/unsubscribe").permitAll()
                it.requestMatchers(
                    "/swagger-ui.html",
                    "/swagger-ui/**",
                    "/v3/api-docs",
                    "/v3/api-docs/**",
                    "/v3/api-docs.yaml",
                    "/webjars/**"
                ).permitAll()
                it.anyRequest().authenticated()
            }
            .exceptionHandling {
                it.authenticationEntryPoint { _, response, _ ->
                    response.status = 401
                    response.characterEncoding = "UTF-8"
                    response.contentType = "application/json"
                    response.writer.write("""{"code": "UNAUTHORIZED","message": "Não autenticado","details":null}""")
                }
            }
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter::class.java)
            .addFilterAfter(profileSetupGuardFilter, JwtAuthenticationFilter::class.java)
        return http.build()    
    }
}        

    