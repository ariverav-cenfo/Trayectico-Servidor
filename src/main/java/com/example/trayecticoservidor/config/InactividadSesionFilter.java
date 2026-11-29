package com.example.trayecticoservidor.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class InactividadSesionFilter extends OncePerRequestFilter {

    private static final Duration MAX_INACTIVIDAD = Duration.ofMinutes(15);
    private final Map<String, Instant> ultimaActividad = new ConcurrentHashMap<>();
    private final Clock clock;

    public InactividadSesionFilter(Clock clock) {
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();

        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof Jwt jwt) {
            String tokenId = jwt.getTokenValue();
            Instant ahora = Instant.now(clock);
            Instant ultima = ultimaActividad.get(tokenId);

            if (ultima != null && Duration.between(ultima, ahora).compareTo(MAX_INACTIVIDAD) > 0) {
                ultimaActividad.remove(tokenId);
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"codigo_error\":\"SESION_EXPIRADA\",\"mensaje\":\"Sesión cerrada por inactividad.\"}");
                return;
            }
            ultimaActividad.put(tokenId, ahora);
        }

        filterChain.doFilter(request, response);
    }
}