package com.upwardforge.helpdesk.common;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.upwardforge.helpdesk.ai.AiNotConfiguredException;
import com.upwardforge.helpdesk.ai.AiServiceException;
import com.upwardforge.helpdesk.security.InvalidApiKeyException;
import com.upwardforge.helpdesk.ticket.InvalidTicketStateException;
import com.upwardforge.helpdesk.ticket.TicketNotFoundException;

/**
 * Turns exceptions into RFC 9457 "problem" JSON, so every error has the same shape:
 * title, status, detail.
 *
 * The parent class already handles Spring's own errors (bad JSON, wrong parameter type, and so on).
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(TicketNotFoundException.class)
    ProblemDetail handleNotFound(TicketNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InvalidTicketStateException.class)
    ProblemDetail handleInvalidState(InvalidTicketStateException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(InvalidApiKeyException.class)
    ProblemDetail handleInvalidApiKey(InvalidApiKeyException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(AiNotConfiguredException.class)
    ProblemDetail handleAiNotConfigured(AiNotConfiguredException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    /** The caller gets a short reason. The full error goes to the server log for whoever runs the API. */
    @ExceptionHandler(AiServiceException.class)
    ProblemDetail handleAiFailure(AiServiceException ex) {
        logger.warn("AI triage failed: " + ex.getMessage(), ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, ex.getMessage());
    }

    /** Adds an "errors" object listing each invalid field and why it was rejected. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "One or more fields are invalid.");
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, status, request);
    }
}
