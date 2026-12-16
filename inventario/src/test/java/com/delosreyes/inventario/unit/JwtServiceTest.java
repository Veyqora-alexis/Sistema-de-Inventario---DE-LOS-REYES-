package com.delosreyes.inventario.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.delosreyes.inventario.config.JwtProperties;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.security.service.JwtService;

/** Tipos de token: un refresh token NO sirve como access token y viceversa. */
class JwtServiceTest {

    private JwtService jwt;
    private User user;

    @BeforeEach
    void setUp() {
        JwtProperties props = new JwtProperties();
        props.setSecret("clave-de-prueba-unitaria-con-mas-de-32-caracteres-123");
        props.setExpiration(60_000);
        props.setRefreshExpiration(120_000);
        props.setIssuer("test");
        jwt = new JwtService(props);
        user = TestData.user("ADMIN");
    }

    @Test
    void accessTokenEsValidoParaAcceder() {
        String access = jwt.generateAccessToken(user);
        assertThat(jwt.isTokenValid(access, user)).isTrue();
        assertThat(jwt.isValidRefreshToken(access)).isFalse();
    }

    @Test
    void refreshTokenNoSirveComoAccessToken() {
        String refresh = jwt.generateRefreshToken(user);
        assertThat(jwt.isTokenValid(refresh, user)).isFalse();
        assertThat(jwt.isValidRefreshToken(refresh)).isTrue();
    }

    @Test
    void tokenAlteradoEsRechazado() {
        String access = jwt.generateAccessToken(user);
        String tampered = access.substring(0, access.length() - 2) + "xx";
        assertThat(jwt.isTokenValid(tampered, user)).isFalse();
        assertThat(jwt.isValidRefreshToken("no-es-un-jwt")).isFalse();
    }

    @Test
    void tokenDeOtroUsuarioEsRechazado() {
        String access = jwt.generateAccessToken(user);
        User other = TestData.user("ADMIN");
        other.setEmail("otro@prueba.local");
        assertThat(jwt.isTokenValid(access, other)).isFalse();
    }
}
