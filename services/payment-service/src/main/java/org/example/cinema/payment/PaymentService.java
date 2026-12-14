package org.example.cinema.payment;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import org.example.cinema.messaging.Outbox;
import org.example.cinema.payment.Payment.Status;
import org.example.cinema.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Simulated payments: the caller chooses the outcome, no money moves. */
@Service
class PaymentService {

  private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

  private final PaymentRepository payments;
  private final Outbox outbox;
  private final MeterRegistry metrics;

  PaymentService(PaymentRepository payments, Outbox outbox, MeterRegistry metrics) {
    this.payments = payments;
    this.outbox = outbox;
    this.metrics = metrics;
    // Prometheus cannot see the first event of a counter that did not exist before it.
    for (Payment.Status status : Payment.Status.values()) {
      count(status, 0);
    }
  }

  record PaymentEvent(UUID bookingId, UUID paymentId, long amount) {}

  Payment get(UUID userId, UUID bookingId) {
    return payments
        .find(bookingId)
        .filter(p -> p.userId().equals(userId))
        .orElseThrow(PaymentService::notFound);
  }

  /**
   * Finishes a payment once. Repeating the same request returns the first result, so no separate
   * idempotency key is needed: the booking ID already identifies the payment.
   */
  @Transactional
  public Payment confirm(UUID userId, UUID bookingId, boolean success) {
    Payment payment =
        payments
            .lock(bookingId)
            .filter(p -> p.userId().equals(userId))
            .orElseThrow(PaymentService::notFound);
    Status outcome = success ? Status.SUCCEEDED : Status.FAILED;
    if (payment.status() == outcome) {
      return payment;
    }
    if (payment.status() != Status.PENDING) {
      throw ApiException.conflict(
          "PAYMENT_CLOSED", "The payment is already " + payment.status().name());
    }
    if (!payment.expiresAt().isAfter(Instant.now())) {
      throw ApiException.conflict("PAYMENT_EXPIRED", "The time to pay has run out");
    }
    move(payment, outcome, success ? "payment.succeeded" : "payment.failed");
    return get(userId, bookingId);
  }

  @Transactional
  public void cancel(UUID bookingId) {
    payments
        .lock(bookingId)
        .filter(p -> p.status() == Status.PENDING)
        .ifPresent(p -> move(p, Status.CANCELLED, null));
  }

  @Transactional
  public void refund(UUID bookingId) {
    payments
        .lock(bookingId)
        .filter(p -> p.status() == Status.SUCCEEDED)
        .ifPresent(p -> move(p, Status.REFUNDED, "payment.refunded"));
  }

  private void move(Payment payment, Status status, String eventType) {
    payments.updateStatus(payment.id(), status);
    if (eventType != null) {
      outbox.add(
          eventType,
          payment.bookingId(),
          new PaymentEvent(payment.bookingId(), payment.id(), payment.amount()));
    }
    count(status, 1);
    log.info("Payment for booking {} is {}", payment.bookingId(), status);
  }

  private static ApiException notFound() {
    return ApiException.notFound("PAYMENT_NOT_FOUND", "Payment does not exist");
  }

  private void count(Payment.Status status, int amount) {
    metrics
        .counter("cinema.payments", "status", status.name().toLowerCase(Locale.ROOT))
        .increment(amount);
  }
}
