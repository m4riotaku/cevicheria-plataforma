package com.cevicheria.platform.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

/**
 * Registra el guardián de negocios y la política CORS.
 *
 * <p>CORS solo se habilita para los orígenes listados en {@code app.cors.allowed-origins}
 * (separados por comas), por ejemplo el dominio donde se publique el frontend. Sin valor, la API
 * no acepta llamadas de otros orígenes, que es lo correcto si el frontend se sirve en el mismo dominio.</p>
 */
@Configuration
public class WebSecurityConfig implements WebMvcConfigurer
{
    private final TenantGuardInterceptor tenantGuard;
    private final List<String> allowedOrigins;

    public WebSecurityConfig(TenantGuardInterceptor tenantGuard,
                             @Value("${app.cors.allowed-origins:}") String allowedOrigins)
    {
        this.tenantGuard = tenantGuard;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry)
    {
        registry.addInterceptor(tenantGuard);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource()
    {
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        if (allowedOrigins.isEmpty()) return source;
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setAllowCredentials(false);
        config.setMaxAge(3600L);
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
