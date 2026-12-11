package ru.farm.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.dao.DataIntegrityViolationException;
import jakarta.validation.ConstraintViolationException;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<?> validation(MethodArgumentNotValidException ex) {
        var errors = ex.getBindingResult().getFieldErrors().stream().collect(Collectors.toMap(
                FieldError::getField, e -> e.getDefaultMessage() == null ? "Некорректное значение" : e.getDefaultMessage(),
                (a, b) -> a));
        return ResponseEntity.unprocessableEntity().body(new ErrorResponse(Instant.now(), 422, "Ошибка проверки данных", errors));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<?> invalidParameter(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.unprocessableEntity().body(new ErrorResponse(Instant.now(), 422,
                "Параметр запроса не прошёл проверку", Map.of()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> unreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity.unprocessableEntity().body(new ErrorResponse(Instant.now(), 422,
                "Некорректный формат данных", Map.of()));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<?> invalidMethodParameter(HandlerMethodValidationException ex) {
        return ResponseEntity.unprocessableEntity().body(new ErrorResponse(Instant.now(), 422,
                "Параметр запроса не прошёл проверку", Map.of()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<?> constraintViolation(ConstraintViolationException ex) {
        Map<String, String> errors = ex.getConstraintViolations().stream().collect(Collectors.toMap(
                violation -> violation.getPropertyPath().toString().substring(
                        violation.getPropertyPath().toString().lastIndexOf('.') + 1),
                violation -> violation.getMessage(), (first, ignored) -> first));
        return ResponseEntity.unprocessableEntity().body(new ErrorResponse(Instant.now(), 422,
                "Параметр запроса не прошёл проверку", errors));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException ex) {
        int status = ex.getStatusCode().value();
        log.warn("Request rejected with HTTP status {}", status);
        return ResponseEntity.status(status).body(new ErrorResponse(Instant.now(), status,
                ex.getReason() == null ? "Запрос не выполнен" : ex.getReason(), Map.of()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<?> conflict(DataIntegrityViolationException ex) {
        log.warn("Database constraint rejected a write request");
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ErrorResponse(Instant.now(), 409, "Запись конфликтует с существующими данными", Map.of()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<?> notFound(NoResourceFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorResponse(Instant.now(), 404, "Запрашиваемый ресурс не найден", Map.of()));
    }

    @ExceptionHandler(AuthorizationDeniedException.class)
    ResponseEntity<?> forbidden(AuthorizationDeniedException ex) {
        log.warn("Request rejected by method-level authorization");
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(Instant.now(), 403, "Недостаточно прав для выполнения операции", Map.of()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(Exception ex) {
        log.error("Unhandled API error", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorResponse(Instant.now(), 500, "Внутренняя ошибка сервера", Map.of()));
    }

    public record ErrorResponse(Instant timestamp, int status, String message, Map<String, String> errors) {}
}
