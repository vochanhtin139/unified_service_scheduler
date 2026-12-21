package com.keyloop.scheduler.api;

import com.keyloop.scheduler.common.BadRequestException;
import com.keyloop.scheduler.common.BookingConflictException;
import com.keyloop.scheduler.common.ResourceNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
@Profile("local")
public class ApiExceptionHandler {

    @ExceptionHandler(BadRequestException.class)
    ResponseEntity<ApiError> badRequest(BadRequestException exception) {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST", exception.getMessage()));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ResponseEntity<ApiError> notFound(ResourceNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiError("NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(BookingConflictException.class)
    ResponseEntity<ApiError> conflict(BookingConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiError("BOOKING_CONFLICT", exception.getMessage()));
    }

    @ExceptionHandler({
            MethodArgumentNotValidException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    ResponseEntity<ApiError> invalidInput(Exception exception) {
        String message = "Request is invalid.";
        if (exception instanceof MethodArgumentNotValidException invalidException) {
            FieldError fieldError = invalidException.getBindingResult().getFieldErrors().stream()
                    .findFirst()
                    .orElse(null);
            if (fieldError != null) {
                message = fieldError.getField() + " " + fieldError.getDefaultMessage();
            }
        } else if (exception instanceof MissingRequestHeaderException missingHeader) {
            message = "Required header is missing: " + missingHeader.getHeaderName();
        }
        return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST", message));
    }
}
