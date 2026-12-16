package com.delosreyes.inventario.modules.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.delosreyes.inventario.modules.audit.service.AuditService;
import com.delosreyes.inventario.modules.auth.entity.PasswordResetToken;
import com.delosreyes.inventario.modules.auth.repository.PasswordResetTokenRepository;
import com.delosreyes.inventario.modules.auth.repository.RefreshTokenRepository;
import com.delosreyes.inventario.modules.receipts.service.EmailService;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.modules.users.repository.UserRepository;
import com.delosreyes.inventario.shared.constants.AppConstants;
import com.delosreyes.inventario.shared.exceptions.BusinessException;

/**
 * PasswordResetService — Recuperación de contraseña por correo.
 *
 * FLUJO:
 *   1. POST /auth/forgot-password {email}: si el usuario existe y está activo,
 *      se genera un código aleatorio de un solo uso (30 min) y se envía por
 *      correo el enlace {app.frontend-url}/reset-password?token=...
 *      La respuesta es SIEMPRE la misma (no revela qué correos existen).
 *   2. POST /auth/reset-password {token, newPassword}: cambia la contraseña,
 *      invalida el código y cierra todas las sesiones del usuario.
 *
 * SIN INTERNET: el correo no puede salir. En la app de escritorio offline el
 * camino es que un ADMIN asigne una contraseña nueva desde Usuarios
 * (PUT /users/{id}/password).
 */
@Service
@Transactional
public class PasswordResetService {

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);
    private static final int TOKEN_MINUTES = 30;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AuditService auditService;

    @Value("${app.frontend-url}")
    private String frontendUrl;

    public PasswordResetService(UserRepository userRepository,
                                PasswordResetTokenRepository tokenRepository,
                                RefreshTokenRepository refreshTokenRepository,
                                PasswordEncoder passwordEncoder,
                                EmailService emailService,
                                AuditService auditService) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailService = emailService;
        this.auditService = auditService;
    }

    public void requestReset(String rawEmail) {
        String email = rawEmail.trim().toLowerCase();

        userRepository.findByEmail(email)
            .filter(User::isEnabled)
            .ifPresentOrElse(user -> {
                tokenRepository.invalidateAllForUser(user.getId());

                String token = newToken();
                PasswordResetToken entity = new PasswordResetToken();
                entity.setUser(user);
                entity.setTokenHash(sha256(token));
                entity.setExpiresAt(LocalDateTime.now().plusMinutes(TOKEN_MINUTES));
                tokenRepository.save(entity);

                String link = frontendUrl.replaceAll("/$", "") + "/reset-password?token=" + token;
                boolean sent = emailService.sendPasswordResetEmail(user.getEmail(), user.getName(), link);
                log.info("Recuperación de contraseña solicitada para {} (correo enviado: {})", email, sent);

                auditService.log(AppConstants.MODULE_AUTH, "FORGOT_PASSWORD",
                    user.getId(), user.getEmail(), String.valueOf(user.getId()),
                    sent ? "Enlace de recuperación enviado" : "Enlace de recuperación NO enviado (correo no disponible)");
            }, () -> log.info("Recuperación solicitada para un email inexistente o inactivo"));
    }

    public void resetPassword(String token, String newPassword) {
        PasswordResetToken entity = tokenRepository.findByTokenHash(sha256(token))
            .filter(PasswordResetToken::isUsable)
            .orElseThrow(() -> new BusinessException("INVALID_RESET_TOKEN",
                "El enlace no es válido o ya venció. Solicita uno nuevo."));

        User user = entity.getUser();
        if (!user.isEnabled() || !user.isAccountNonLocked()) {
            throw new BusinessException("USER_DISABLED",
                "La cuenta está suspendida o desactivada. Contacte al administrador.");
        }

        user.setPassword(passwordEncoder.encode(newPassword));
        userRepository.save(user);

        entity.setUsedAt(LocalDateTime.now());
        tokenRepository.save(entity);
        tokenRepository.invalidateAllForUser(user.getId());
        refreshTokenRepository.revokeAllByUserId(user.getId());

        auditService.log(AppConstants.MODULE_AUTH, "RESET_PASSWORD",
            user.getId(), user.getEmail(), String.valueOf(user.getId()),
            "Contraseña restablecida con enlace de recuperación");
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
