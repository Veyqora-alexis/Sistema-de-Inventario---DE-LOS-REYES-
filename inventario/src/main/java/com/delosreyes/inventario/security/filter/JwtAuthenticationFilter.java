package com.delosreyes.inventario.security.filter;

import java.io.IOException;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.delosreyes.inventario.security.service.JwtService;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserDetailsService userDetailsService;

    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService userDetailsService) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {

        String path = request.getServletPath();

        // CORRECCIÓN: antes se excluía TODO lo que empezara con "/auth/",
        // pero eso incluía rutas que SÍ necesitan saber quién es el usuario
        // (change-password, logout, profile, profile/avatar). Al saltarse el
        // filtro, el SecurityContext quedaba vacío y @AuthenticationPrincipal
        // resolvía null en el controller → NullPointerException al intentar
        // usar ese "user" nulo (ej. user.setAvatarUrl(...)).
        // Ahora solo se excluyen, una por una, las rutas que de verdad son
        // públicas (no requieren token).
        boolean isPublicAuthRoute =
                path.equals("/auth/login")
                || path.equals("/auth/refresh")
                || path.equals("/auth/forgot-password")
                || path.equals("/auth/reset-password");

        if (isPublicAuthRoute || path.startsWith("/swagger-ui")) {
            filterChain.doFilter(request, response);
            return;
        }

        final String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            String jwt = authHeader.substring(7);
            String email = jwtService.extractUsername(jwt);

            if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {

                UserDetails userDetails = userDetailsService.loadUserByUsername(email);

                // Además del token, la cuenta debe seguir ACTIVA: un usuario
                // suspendido o desactivado pierde el acceso de inmediato, sin
                // esperar a que venza su access token.
                if (jwtService.isTokenValid(jwt, userDetails)
                        && userDetails.isEnabled()
                        && userDetails.isAccountNonLocked()) {

                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(
                                    userDetails,
                                    null,
                                    userDetails.getAuthorities()
                            );

                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            }

        } catch (Exception e) {
            // Token inválido o usuario inexistente: la petición sigue SIN
            // autenticar y Spring Security responde 401 si la ruta lo exige.
            logger.debug("JWT rechazado: " + e.getMessage());
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}