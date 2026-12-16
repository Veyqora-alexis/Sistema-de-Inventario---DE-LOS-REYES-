package com.delosreyes.inventario.security.service;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.SecretKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import com.delosreyes.inventario.config.JwtProperties;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final int MIN_SECRET_LENGTH_BYTES = 32;

    private final JwtProperties jwtProperties;
    private final SecretKey signingKey;

    public JwtService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
        this.signingKey = buildSigningKey();
    }

    // VALIDACIÓN SECRET 

    private SecretKey buildSigningKey() {
        String secret = jwtProperties.getSecret();

        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT_SECRET no está configurado");
        }

        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);

        if (keyBytes.length < MIN_SECRET_LENGTH_BYTES) {
            throw new IllegalStateException(
                "JWT_SECRET demasiado corto. Usa mínimo 32 caracteres (HS256)."
            );
        }

        return Keys.hmacShaKeyFor(keyBytes);
    }

    // TOKENS

    public String generateAccessToken(UserDetails userDetails) {
        return generateAccessToken(userDetails, new HashMap<>());
    }

    //  ESTE ES EL QUE TE FALTABA (FIX DEL ERROR DE COMPILACIÓN)
    public String generateAccessToken(UserDetails userDetails, Map<String, Object> extraClaims) {

        if (extraClaims == null) {
            extraClaims = new HashMap<>();
        }

        extraClaims.put("type", "access");

        return buildToken(userDetails, jwtProperties.getExpiration(), extraClaims);
    }

    public String generateRefreshToken(UserDetails userDetails) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("type", "refresh");

        return buildToken(userDetails, jwtProperties.getRefreshExpiration(), claims);
    }

    private String buildToken(
            UserDetails userDetails,
            long expiration,
            Map<String, Object> claims
    ) {
        return Jwts.builder()
            .subject(userDetails.getUsername())
            .claims(claims)
            .issuer(jwtProperties.getIssuer())
            .issuedAt(new Date())
            .expiration(new Date(System.currentTimeMillis() + expiration))
            .signWith(signingKey)
            .compact();
    }

    // ================= CLAIMS =================

    public String extractUsername(String token) {
        return extractClaims(token).getSubject();
    }

    public Date extractExpiration(String token) {
        return extractClaims(token).getExpiration();
    }

    /** Devuelve el claim "type" ("access" o "refresh"), o null si no existe. */
    public String extractType(String token) {
        Object type = extractClaims(token).get("type");
        return type != null ? type.toString() : null;
    }

    /**
     * Valida firma, vencimiento y que el token sea de tipo "refresh".
     * Se usa en /auth/refresh antes de consultar la BD.
     */
    public boolean isValidRefreshToken(String token) {
        try {
            Claims claims = extractClaims(token);
            return "refresh".equals(claims.get("type"))
                && !claims.getExpiration().before(new Date());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Claims extractClaims(String token) {
        try {
            return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        } catch (JwtException e) {
            throw new RuntimeException("JWT inválido: " + e.getMessage());
        }
    }

    // ================= VALIDACIÓN =================

    /**
     * Token de ACCESO válido: firma correcta, no vencido, pertenece al usuario
     * y es de tipo "access". Sin la verificación del tipo, un refresh token
     * (7 días de vida) podía usarse como access token y seguía funcionando
     * incluso después del logout.
     */
    public boolean isTokenValid(String token, UserDetails userDetails) {
        try {
            Claims claims = extractClaims(token);

            return claims.getSubject().equals(userDetails.getUsername())
                && "access".equals(claims.get("type"))
                && !claims.getExpiration().before(new Date());

        } catch (RuntimeException e) {
            log.debug("Token rechazado: {}", e.getMessage());
            return false;
        }
    }
}