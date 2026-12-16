package com.delosreyes.inventario.modules.auth.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.delosreyes.inventario.modules.auth.dto.AuthDtos;
import com.delosreyes.inventario.modules.auth.service.AuthService;
import com.delosreyes.inventario.modules.auth.service.PasswordResetService;
import com.delosreyes.inventario.modules.auth.service.RefreshCookieService;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.shared.exceptions.UnauthorizedException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * AuthController — Login, sesión y contraseña.
 *
 * SESIÓN:
 *   - /login devuelve el access token en el JSON y deja el refresh token en
 *     la cookie HttpOnly "dlr_refresh".
 *   - /refresh lee esa cookie (o, por compatibilidad, el body) y devuelve un
 *     access token nuevo.
 *   - /logout revoca los refresh tokens y borra la cookie. Funciona aunque el
 *     access token ya haya vencido.
 *
 * Se eliminaron los endpoints temporales /auth/encode y /auth/debug-password:
 * eran públicos y el segundo revelaba si el admin seguía con la contraseña
 * por defecto.
 */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final RefreshCookieService refreshCookieService;

    public AuthController(
            AuthService authService,
            PasswordResetService passwordResetService,
            RefreshCookieService refreshCookieService) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
        this.refreshCookieService = refreshCookieService;
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDtos.LoginResponse> login(
            @Valid @RequestBody AuthDtos.LoginRequest request,
            HttpServletRequest httpRequest) {

        AuthDtos.LoginResponse response = authService.login(request, httpRequest.getRemoteAddr());

        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookieService.create(response.getRefreshToken()).toString())
            .body(response);
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthDtos.LoginResponse> refresh(
            @CookieValue(name = RefreshCookieService.COOKIE_NAME, required = false) String cookieToken,
            @RequestBody(required = false) AuthDtos.RefreshTokenRequest body) {

        String token = (cookieToken != null && !cookieToken.isBlank())
            ? cookieToken
            : (body != null ? body.getRefreshToken() : null);

        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("No hay una sesión activa. Inicie sesión nuevamente.");
        }

        try {
            return ResponseEntity.ok(authService.refreshToken(token));
        } catch (UnauthorizedException e) {
            // Cookie inválida o revocada: se borra para no reintentar con ella.
            return ResponseEntity.status(401)
                .header(HttpHeaders.SET_COOKIE, refreshCookieService.clear().toString())
                .build();
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @AuthenticationPrincipal User user,
            @CookieValue(name = RefreshCookieService.COOKIE_NAME, required = false) String cookieToken) {

        authService.logout(user, cookieToken);
        return ResponseEntity.noContent()
            .header(HttpHeaders.SET_COOKIE, refreshCookieService.clear().toString())
            .build();
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody AuthDtos.ChangePasswordRequest request) {

        requireUser(user);
        authService.changePassword(user, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Void> forgotPassword(
            @Valid @RequestBody AuthDtos.ForgotPasswordRequest request) {

        passwordResetService.requestReset(request.getEmail());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(
            @Valid @RequestBody AuthDtos.ResetPasswordRequest request) {

        passwordResetService.resetPassword(request.getToken(), request.getNewPassword());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/profile")
    public ResponseEntity<AuthDtos.LoginResponse> updateProfile(
            @AuthenticationPrincipal User user,
            @Valid @RequestBody AuthDtos.UpdateProfileRequest request) {

        requireUser(user);
        return ResponseEntity.ok(authService.updateProfile(user, request));
    }

    @PostMapping("/profile/avatar")
    public ResponseEntity<AuthDtos.LoginResponse> uploadAvatar(
            @AuthenticationPrincipal User user,
            @RequestParam("file") MultipartFile file) {

        requireUser(user);
        return ResponseEntity.ok(authService.updateAvatar(user, file));
    }

    // Las rutas /auth/** son públicas en SecurityConfig (login, refresh...),
    // así que las que necesitan usuario lo verifican aquí: 401 en vez de NPE.
    private static void requireUser(User user) {
        if (user == null) {
            throw new UnauthorizedException("Sesión no válida o expirada. Inicie sesión nuevamente.");
        }
    }
}
