package org.example.cinema.payment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments/{bookingId}")
class PaymentController {

  private final PaymentService payments;

  PaymentController(PaymentService payments) {
    this.payments = payments;
  }

  enum Outcome {
    SUCCESS,
    FAILURE
  }

  record ConfirmRequest(@NotNull Outcome outcome) {}

  @GetMapping
  Payment get(@AuthenticationPrincipal Jwt user, @PathVariable UUID bookingId) {
    return payments.get(userId(user), bookingId);
  }

  @PostMapping("/confirm")
  Payment confirm(
      @AuthenticationPrincipal Jwt user,
      @PathVariable UUID bookingId,
      @Valid @RequestBody ConfirmRequest request) {
    return payments.confirm(userId(user), bookingId, request.outcome() == Outcome.SUCCESS);
  }

  private static UUID userId(Jwt user) {
    return UUID.fromString(user.getSubject());
  }
}
