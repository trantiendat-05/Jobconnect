package com.jobconnect.common.service;

import com.jobconnect.security.ApiSecurityErrorHandler.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> conflict(Exception exception,HttpServletRequest request){return ResponseEntity.status(409).body(new ApiError("CONFLICT","Data conflicts with an existing record.",List.of(),Instant.now().toString(),request.getRequestURI()));}
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> tooLarge(Exception exception,HttpServletRequest request){return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST","Resume exceeds the 10 MB upload limit.",List.of(),Instant.now().toString(),request.getRequestURI()));}
    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ApiError> handleDomain(DomainException exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(exception.getStatus());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        return ResponseEntity.status(status).body(new ApiError(status.name(), exception.getMessage(), List.of(),
                Instant.now().toString(), request.getRequestURI()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception,
                                                     HttpServletRequest request) {
        List<Map<String, String>> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(), "message", "Dữ liệu không hợp lệ"))
                .toList();
        return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST", "Dữ liệu đầu vào không hợp lệ.",
                errors, Instant.now().toString(), request.getRequestURI()));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class,
            ConstraintViolationException.class, org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    public ResponseEntity<ApiError> handleBadRequest(Exception exception, HttpServletRequest request) {
        return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST", "Dữ liệu đầu vào không hợp lệ.",
                List.of(), Instant.now().toString(), request.getRequestURI()));
    }
}
