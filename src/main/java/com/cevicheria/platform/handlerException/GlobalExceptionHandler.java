package com.cevicheria.platform.handlerException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler
{
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex)
    {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler({BadRequestException.class, InvalidEntityDataException.class})
    public ResponseEntity<ApiError> handleBadRequest(RuntimeException ex)
    {
        return error(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(ResourceConflictException.class)
    public ResponseEntity<ApiError> handleConflict(ResourceConflictException ex)
    {
        return error(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ForbiddenOperationException.class)
    public ResponseEntity<ApiError> handleForbidden(ForbiddenOperationException ex)
    {
        return error(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(UnauthenticatedRequestException.class)
    public ResponseEntity<ApiError> handleUnauthenticated(UnauthenticatedRequestException ex)
    {
        return error(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex)
    {
        return error(HttpStatus.BAD_REQUEST,
                "El parámetro '" + ex.getName() + "' no tiene un formato válido");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleInvalidBody(HttpMessageNotReadableException ex)
    {
        org.slf4j.LoggerFactory.getLogger(getClass()).warn("Cuerpo JSON no válido: {}", ex.getMostSpecificCause().toString());
        return error(HttpStatus.BAD_REQUEST,
                "El cuerpo de la solicitud contiene datos inválidos");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleIntegrityConflict(DataIntegrityViolationException ex)
    {
        if (ex.getCause() instanceof org.hibernate.exception.ConstraintViolationException cause)
            return handleConstraint(cause);
        return error(HttpStatus.CONFLICT,
                "La operación entra en conflicto con registros relacionados o valores duplicados");
    }

    /** Choques con restricciones de la base que no pasaron por un repositorio (flush dentro del servicio). */
    @ExceptionHandler(org.hibernate.exception.ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraint(org.hibernate.exception.ConstraintViolationException ex)
    {
        // 1451 en MariaDB: otros registros todavía apuntan a lo que se quiere borrar.
        if (ex.getErrorCode() == 1451)
            return error(HttpStatus.CONFLICT, "No se puede eliminar porque ya se usó en otros registros. Desactívalo para que deje de aparecer");
        String name = ex.getConstraintName() == null ? "" : ex.getConstraintName().toLowerCase();
        String message = name.contains("external_reference")
                ? "Ese número de operación ya está registrado en otro pago"
                : name.contains("operation_key") || name.contains("application_key")
                ? "Esta operación ya se registró; actualiza la pantalla"
                : name.endsWith("_document_type_document_number")
                ? "Ese número de documento ya está registrado en tu cevichería"
                : name.endsWith("_business_id_name")
                ? "Ese nombre ya se usa en tu cevichería. Si es de otro local, agrégale el nombre del local"
                : "La operación entra en conflicto con registros relacionados o valores duplicados";
        return error(HttpStatus.CONFLICT, message);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex)
    {
        return error(HttpStatus.BAD_REQUEST, ex.getMessage() == null ? "Datos inválidos" : ex.getMessage());
    }

    /**
     * Último recurso: devuelve un JSON con el código correcto. Antes, cualquier error inesperado terminaba
     * en la página /error de Spring, que exige sesión, y el cliente recibía un 401 que cerraba la sesión.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception ex)
    {
        if (ex instanceof org.springframework.web.ErrorResponse response)
        {
            HttpStatus status = HttpStatus.resolve(response.getStatusCode().value());
            if (status == null) status = HttpStatus.BAD_REQUEST;
            return error(status, status.is4xxClientError() ? "Solicitud no válida" : "Error del servidor");
        }
        LOG.error("Error no controlado", ex);
        return error(HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocurrió un error inesperado. Intenta de nuevo o contacta al administrador.");
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private ResponseEntity<ApiError> error(HttpStatus status, String message)
    {
        return ResponseEntity.status(status)
                .body(new ApiError(status.value(), message));
    }
}
