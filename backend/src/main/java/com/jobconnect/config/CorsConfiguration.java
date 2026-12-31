package com.jobconnect.config;
import org.springframework.context.annotation.*;
import org.springframework.web.cors.*;
import org.springframework.beans.factory.annotation.Value;
import java.util.List;
@Configuration
public class CorsConfiguration {
 @Bean public CorsConfigurationSource corsConfigurationSource(@Value("${FRONTEND_URL:http://localhost:5173}") String origin){var c=new org.springframework.web.cors.CorsConfiguration();c.setAllowedOrigins(List.of(origin,"http://127.0.0.1:5173"));c.setAllowedMethods(List.of("GET","POST","PATCH","PUT","DELETE","OPTIONS"));c.setAllowedHeaders(List.of("Authorization","Content-Type"));c.setExposedHeaders(List.of("Content-Disposition"));c.setAllowCredentials(false);var source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/api/**",c);return source;}
}
