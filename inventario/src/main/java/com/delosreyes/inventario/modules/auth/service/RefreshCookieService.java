package com.delosreyes.inventario.modules.auth.service;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.delosreyes.inventario.config.JwtProperties;

/**
 * RefreshCookieService — Crea y borra la cookie HttpOnly del refresh token.
 *
 * El frontend nunca ve el refresh token (JavaScript no puede leer cookies
 * HttpOnly): el navegador la envía sola a /api/v1/auth/** . Así un script
 * malicioso en la página no puede robar la sesión de larga duración.
 *
 * SameSite=Strict: la cookie solo viaja cuando el frontend se sirve desde el
 * mismo sitio que la API (app de escritorio, proxy de Vite o la misma IP).
 */
@Component
public class RefreshCookieService {

    public static final String COOKIE_NAME = "dlr_refresh";

    private final JwtProperties jwtProperties;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    @Value("${app.cookie.secure:false}")
    private boolean secure;

    public RefreshCookieService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
    }

    public ResponseCookie create(String refreshToken) {
        return base(refreshToken)
            .maxAge(Duration.ofMillis(jwtProperties.getRefreshExpiration()))
            .build();
    }

    public ResponseCookie clear() {
        return base("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(COOKIE_NAME, value)
            .httpOnly(true)
            .secure(secure)
            .sameSite("Strict")
            .path(contextPath + "/auth");
    }
}
