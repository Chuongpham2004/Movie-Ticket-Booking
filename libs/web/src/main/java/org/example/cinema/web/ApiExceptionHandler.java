package org.example.cinema.web;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  record FieldViolation(String field, String message) {}

  @ExceptionHandler
  ResponseEntity<ProblemDetail> handle(ApiException ex) {
    return ResponseEntity.status(ex.status())
        .body(problem(ex.status(), ex.code(), ex.getMessage()));
  }

  /** Left to Spring Security, which decides between 401 and 403. */
  @ExceptionHandler
  void handle(AccessDeniedException ex) {
    throw ex;
  }

  @ExceptionHandler
  ResponseEntity<ProblemDetail> handle(Exception ex) {
    log.error("Unhandled exception", ex);
    var status = HttpStatus.INTERNAL_SERVER_ERROR;
    return ResponseEntity.status(status)
        .body(problem(status, "INTERNAL_ERROR", "Unexpected error"));
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    List<FieldViolation> errors =
        ex.getFieldErrors().stream()
            .map(e -> new FieldViolation(e.getField(), e.getDefaultMessage()))
            .toList();
    ProblemDetail body = problem(status, "VALIDATION_FAILED", "Request validation failed");
    body.setProperty("errors", errors);
    return handleExceptionInternal(ex, body, headers, status, request);
  }

  /** Gives errors raised by Spring MVC itself the same fields as our own. */
  @Override
  protected ResponseEntity<Object> createResponseEntity(
      Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (body instanceof ProblemDetail problem
        && (problem.getProperties() == null || !problem.getProperties().containsKey("code"))) {
      addCommonFields(problem, status.is5xxServerError() ? "INTERNAL_ERROR" : "INVALID_REQUEST");
    }
    return super.createResponseEntity(body, headers, status, request);
  }

  private static ProblemDetail problem(HttpStatusCode status, String code, String detail) {
    ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
    addCommonFields(body, code);
    return body;
  }

  private static void addCommonFields(ProblemDetail body, String code) {
    body.setProperty("code", code);
    body.setProperty("correlationId", MDC.get(CorrelationId.MDC_KEY));
  }
}
