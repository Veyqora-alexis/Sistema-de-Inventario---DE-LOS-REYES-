package com.delosreyes.inventario.modules.auth.service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.delosreyes.inventario.config.JwtProperties;
import com.delosreyes.inventario.modules.audit.service.AuditService;
import com.delosreyes.inventario.modules.auth.dto.AuthDtos;
import com.delosreyes.inventario.modules.auth.entity.RefreshToken;
import com.delosreyes.inventario.modules.auth.repository.RefreshTokenRepository;
import com.delosreyes.inventario.modules.users.entity.User;
import com.delosreyes.inventario.modules.users.repository.UserRepository;
import com.delosreyes.inventario.modules.users.service.AvatarStorageService;
import com.delosreyes.inventario.security.service.JwtService;
import com.delosreyes.inventario.shared.exceptions.BusinessException;
import com.delosreyes.inventario.shared.exceptions.DuplicateResourceException;
import com.delosreyes.inventario.shared.exceptions.ResourceNotFoundException;
import com.delosreyes.inventario.shared.exceptions.UnauthorizedException;

/**
 * AuthService — Lógica de autenticación JWT.
 *
 * CORRECCIONES APLICADAS:
 *  1. El catch genérico "catch (Exception e)" ocultaba todas las excepciones
 *     de Spring Security (BadCredentialsException, DisabledException, LockedException)
 *     y las convertía en UnauthorizedException → HTTP 403. Ahora cada excepción
 *     se relanza tal como viene para que GlobalExceptionHandler las mapee
 *     correctamente a HTTP 401 (BadCredentials, Disabled).
 *
 *  2. Se eliminó la validación manual de estado (INACTIVE/SUSPENDED) después
 *     del authenticationManager.authenticate(). User implementa UserDetails:
 *     isEnabled() devuelve false si INACTIVE → Spring lanza DisabledException,
 *     isAccountNonLocked() devuelve false si SUSPENDED → Spring lanza LockedException.
 *
 *  3. Logs mejorados: se distingue entre error de credenciales y error interno.
 */
@Service
@Transactional
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final AvatarStorageService avatarStorageService;

    public AuthService(AuthenticationManager authenticationManager,
                       UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       JwtService jwtService,
                       JwtProperties jwtProperties,
                       PasswordEncoder passwordEncoder,
                       AuditService auditService,
                       AvatarStorageService avatarStorageService) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.avatarStorageService = avatarStorageService;
    }

    // LOGIN

    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request, String ipAddress) {

        log.debug("Intento de login para: {}", request.getEmail());

        try {
            authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                    request.getEmail(),
                    request.getPassword()
                )
            );
        } catch (BadCredentialsException e) {
            log.warn("Credenciales inválidas para: {}", request.getEmail());
            throw e;
        } catch (DisabledException e) {
            log.warn("Cuenta desactivada: {}", request.getEmail());
            throw e;
        } catch (LockedException e) {
            log.warn("Cuenta bloqueada/suspendida: {}", request.getEmail());
            throw e;
        }

        User user = userRepository.findByEmail(request.getEmail())
            .orElseThrow(() -> {
                log.error("Usuario autenticado correctamente pero no encontrado en BD: {}",
                    request.getEmail());
                return new ResourceNotFoundException("Usuario", "email", request.getEmail());
            });

        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("role", user.getRole().getName());
        extraClaims.put("userId", user.getId());

        String accessToken = jwtService.generateAccessToken(user, extraClaims);
        String refreshToken = jwtService.generateRefreshToken(user);

        saveRefreshToken(user, refreshToken);

        user.setLastLogin(LocalDateTime.now());
        userRepository.save(user);

        try {
            auditService.logLogin(user.getId(), user.getEmail(), ipAddress);
        } catch (Exception e) {
            log.error("Error al registrar auditoría de login para {}: {}", 
                user.getEmail(), e.getMessage());
        }

        log.info("Login exitoso: {} [{}] desde IP: {}", 
            user.getEmail(), user.getRole().getName(), ipAddress);

        return AuthDtos.LoginResponse.builder()
            .userId(user.getId())
            .name(user.getName())
            .email(user.getEmail())
            .role(user.getRole().getName())
            .avatarUrl(user.getAvatarUrl())
            .permissions(user.getPermissionCodes())
            .accessToken(accessToken)
            .refreshToken(refreshToken)
            .expiresIn(jwtProperties.getExpiration())
            .build();
    }
        // REFRESH TOKEN

    @Transactional(readOnly = false)
    public AuthDtos.LoginResponse refreshToken(String tokenValue) {

        // 1. Firma, vencimiento y tipo "refresh" (un access token no sirve aquí)
        if (!jwtService.isValidRefreshToken(tokenValue)) {
            throw new UnauthorizedException("Refresh token inválido. Inicie sesión nuevamente.");
        }

        // 2. Debe existir en BD y no estar revocado (logout / cambio de contraseña)
        RefreshToken refreshToken = refreshTokenRepository.findByToken(tokenValue)
            .orElseThrow(() -> new UnauthorizedException("Refresh token inválido"));

        if (!refreshToken.isValid()) {
            throw new UnauthorizedException("Refresh token expirado o revocado. Inicie sesión nuevamente.");
        }

        User user = refreshToken.getUser();

        // 3. La cuenta debe seguir activa: un usuario suspendido no renueva sesión
        if (!user.isEnabled() || !user.isAccountNonLocked()) {
            refreshTokenRepository.revokeAllByUserId(user.getId());
            throw new UnauthorizedException("La cuenta está suspendida o desactivada.");
        }

        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("role", user.getRole().getName());
        extraClaims.put("userId", user.getId());

        String newAccessToken = jwtService.generateAccessToken(user, extraClaims);

        log.debug("Access token renovado para: {}", user.getEmail());

        return AuthDtos.LoginResponse.builder()
            .userId(user.getId())
            .name(user.getName())
            .email(user.getEmail())
            .role(user.getRole().getName())
            .avatarUrl(user.getAvatarUrl())
            .permissions(user.getPermissionCodes())
            .accessToken(newAccessToken)
            .refreshToken(tokenValue)
            .expiresIn(jwtProperties.getExpiration())
            .build();
    }


    // LOGOUT

    /**
     * Cierra la sesión. Si el access token ya venció (user == null) se usa la
     * cookie del refresh token para saber de quién es la sesión. Antes esto
     * lanzaba NullPointerException (visto en los logs de septiembre).
     */
    public void logout(User user, String refreshTokenValue) {
        User target = user;

        if (target == null && refreshTokenValue != null && !refreshTokenValue.isBlank()) {
            target = refreshTokenRepository.findByToken(refreshTokenValue)
                .map(RefreshToken::getUser)
                .orElse(null);
        }

        if (target == null) {
            return; // no hay sesión que cerrar; la cookie se borra igual
        }

        refreshTokenRepository.revokeAllByUserId(target.getId());
        auditService.logLogout(target.getId(), target.getEmail());
        log.info("Logout: {}", target.getEmail());
    }


    // CHANGE PASSWORD

    public void changePassword(User currentUser, AuthDtos.ChangePasswordRequest request) {

        if (!passwordEncoder.matches(request.getCurrentPassword(), currentUser.getPassword())) {
            throw new BusinessException("INVALID_PASSWORD", "La contraseña actual es incorrecta");
        }

        currentUser.setPassword(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(currentUser);

        refreshTokenRepository.revokeAllByUserId(currentUser.getId());

        auditService.log("AUTH", "CHANGE_PASSWORD",
            currentUser.getId(), currentUser.getEmail(),
            String.valueOf(currentUser.getId()), "Contraseña actualizada");
    }


    // ACTUALIZAR PERFIL (nombre / email)

    public AuthDtos.LoginResponse updateProfile(User user, AuthDtos.UpdateProfileRequest request) {
        String newEmail = request.getEmail().trim().toLowerCase();

        if (!newEmail.equals(user.getEmail()) && userRepository.existsByEmail(newEmail)) {
            throw new DuplicateResourceException("Usuario", "email", newEmail);
        }

        user.setName(request.getName().trim());
        user.setEmail(newEmail);
        userRepository.save(user);

        auditService.log("AUTH", "UPDATE_PROFILE",
            user.getId(), user.getEmail(),
            String.valueOf(user.getId()), "Perfil actualizado (nombre/email)");

        return toProfileResponse(user);
    }

    // ACTUALIZAR FOTO DE PERFIL

    public AuthDtos.LoginResponse updateAvatar(User user, MultipartFile file) {
        String avatarUrl = avatarStorageService.store(file);
        user.setAvatarUrl(avatarUrl);
        userRepository.save(user);

        auditService.log("AUTH", "UPDATE_AVATAR",
            user.getId(), user.getEmail(),
            String.valueOf(user.getId()), "Foto de perfil actualizada");

        return toProfileResponse(user);
    }

    // No genera tokens nuevos — el front solo usa esta respuesta para
    // refrescar los datos del usuario en el store, la sesión sigue igual.
    private AuthDtos.LoginResponse toProfileResponse(User user) {
        return AuthDtos.LoginResponse.builder()
            .userId(user.getId())
            .name(user.getName())
            .email(user.getEmail())
            .role(user.getRole().getName())
            .avatarUrl(user.getAvatarUrl())
            // Sin esto el frontend recibía permissions=null y, al mezclarlo en
            // el store, el trabajador perdía sus permisos en pantalla.
            .permissions(user.getPermissionCodes())
            .build();
    }


    // PRIVATE

    private void saveRefreshToken(User user, String tokenValue) {

        RefreshToken token = new RefreshToken();

        token.setToken(tokenValue);
        token.setUser(user);
        token.setExpiresAt(LocalDateTime.now().plusSeconds(
            jwtProperties.getRefreshExpiration() / 1000));

        refreshTokenRepository.save(token);
    }
}