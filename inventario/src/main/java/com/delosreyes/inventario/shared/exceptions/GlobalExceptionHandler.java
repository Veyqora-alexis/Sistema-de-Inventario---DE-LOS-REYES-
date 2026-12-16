package com.delosreyes.inventario.shared.exceptions;

import java.util.List;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import com.delosreyes.inventario.shared.responses.ApiResponse;

import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ============================================================
    // 404 - Recurso no encontrado
    // ============================================================
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleResourceNotFound(ResourceNotFoundException ex) {
        log.warn("Recurso no encontrado: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ============================================================
    // 409 - Duplicados
    // ============================================================
    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiResponse<Void>> handleDuplicateResource(DuplicateResourceException ex) {
        log.warn("Recurso duplicado: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ============================================================
    // 422 - Reglas de negocio
    // ============================================================
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException ex) {
        log.warn("Error de negocio [{}]: {}", ex.getErrorCode(), ex.getMessage());

        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ============================================================
    // 400 - Validaciones
    // ============================================================
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationErrors(MethodArgumentNotValidException ex) {

        List<String> errors = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(FieldError::getDefaultMessage)
                .sorted()
                .collect(Collectors.toList());

        log.warn("Errores de validación: {}", errors);

        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("Error de validación", errors));
    }

    // ============================================================
    // 401 - Bad credentials
    // ============================================================
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiResponse<Void>> handleBadCredentials(BadCredentialsException ex) {

        log.warn("Credenciales incorrectas: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error("Email o contraseña incorrectos"));
    }

    // ============================================================
    // 401 - Usuario no encontrado (🔥 NUEVO)
    // ============================================================
    @ExceptionHandler(UsernameNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleUserNotFound(UsernameNotFoundException ex) {

        log.warn("Usuario no encontrado: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error("Usuario o contraseña incorrectos"));
    }

    // ============================================================
    // 401 - Usuario desactivado
    // ============================================================
    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ApiResponse<Void>> handleDisabledUser(DisabledException ex) {

        log.warn("Usuario desactivado: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error("Usuario desactivado. Contacte al administrador"));
    }

    // ============================================================
    // 423 - Usuario bloqueado
    // ============================================================
    @ExceptionHandler(LockedException.class)
    public ResponseEntity<ApiResponse<Void>> handleLockedUser(LockedException ex) {

        log.warn("Usuario bloqueado: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.LOCKED)
                .body(ApiResponse.error("Usuario bloqueado. Contacte al administrador"));
    }

    // ============================================================
    // 403 - Acceso denegado
    // ============================================================
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDenied(AccessDeniedException ex) {

        log.warn("Acceso denegado: {}", ex.getMessage());

        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error("No tiene permisos para realizar esta acción"));
    }

    // ============================================================
    // 401 - Sesión inválida/expirada (el frontend renueva la sesión con 401)
    // ============================================================
    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnauthorized(UnauthorizedException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(ex.getMessage()));
    }

    // ============================================================
    // 400 - Errores de la petición
    // ============================================================
    @ExceptionHandler({
        MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class,
        HttpMessageNotReadableException.class,
        ConstraintViolationException.class,
        HandlerMethodValidationException.class,
        PropertyReferenceException.class,
        MultipartException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception ex) {
        log.warn("Petición inválida: {}", ex.getMessage());
        String message;
        if (ex instanceof MissingServletRequestParameterException e) {
            message = "Falta el parámetro obligatorio '" + e.getParameterName() + "'";
        } else if (ex instanceof MethodArgumentTypeMismatchException e) {
            message = "El valor de '" + e.getName() + "' no es válido";
        } else if (ex instanceof HttpMessageNotReadableException) {
            message = "El cuerpo de la petición no es válido (revise los datos enviados)";
        } else if (ex instanceof MultipartException) {
            message = "No se pudo leer el archivo enviado";
        } else {
            message = "Datos de la petición no válidos";
        }
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiResponse.error(message));
    }

    // 404 - Ruta inexistente (antes caía en el 500 genérico, visto en logs)
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResource(NoResourceFoundException ex) {
        log.warn("Ruta inexistente: {}", ex.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiResponse.error("El recurso solicitado no existe"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiResponse.error("Método HTTP no permitido para esta ruta"));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(ApiResponse.error("Formato de contenido no soportado"));
    }

    // ============================================================
    // 409 - Integridad de datos (únicos, CHECK de stock, claves foráneas).
    // Antes caían en el 500 y se devolvía el mensaje SQL al cliente.
    // ============================================================
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleDataIntegrity(DataIntegrityViolationException ex) {
        String detail = ex.getMostSpecificCause().getMessage();
        log.warn("Violación de integridad de datos: {}", detail);

        String message = "La operación no se pudo completar porque entra en conflicto con datos existentes";
        if (detail != null) {
            String d = detail.toLowerCase();
            if (d.contains("chk_stock_non_negative")) {
                message = "Stock insuficiente: la operación dejaría el stock en negativo";
            } else if (d.contains("ux_products_code_active") || d.contains("products_code_key")) {
                message = "Ya existe un producto activo con ese código";
            } else if (d.contains("document_number")) {
                message = "Ya existe un cliente con ese número de documento";
            } else if (d.contains("users_email_key")) {
                message = "Ya existe un usuario con ese email";
            } else if (d.contains("foreign key")) {
                message = "No se puede completar: el registro está siendo usado por otros datos";
            } else if (d.contains("duplicate key") || d.contains("unique")) {
                message = "Ya existe un registro con esos datos";
            }
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiResponse.error(message));
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ApiResponse<Void>> handleLocking(PessimisticLockingFailureException ex) {
        log.warn("Conflicto de concurrencia: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error("Otro usuario está modificando el mismo producto. Intente de nuevo."));
    }

    // ============================================================
    // 413 - Archivos grandes
    // ============================================================
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {

        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(ApiResponse.error("El archivo excede el tamaño máximo permitido"));
    }

    // ============================================================
    // 500 - Error no previsto
    // ============================================================
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleGenericException(Exception ex) {

        // El detalle completo queda en el log; al cliente no se le envían
        // mensajes internos (SQL, clases, rutas).
        log.error("ERROR INTERNO:", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error("Ocurrió un error interno. Si persiste, revise el registro (logs) del sistema."));
    }
}