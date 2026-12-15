package org.example.cinema.booking;

import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.example.cinema.booking.Booking.SagaState;
import org.example.cinema.booking.Booking.Status;
import org.example.cinema.messaging.Outbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates booking, seats and payment. Every step locks the booking, checks its state and then
 * saves the new state together with the message for the next step.
 *
 * <pre>
 * AWAITING_PAYMENT -- payment.succeeded --> COMPLETED
 *                  -- payment.failed ----> RELEASED
 *                  -- hold expired ------> RELEASED
 * AWAITING_PAYMENT -- showtime cancelled --> RELEASED
 * COMPLETED -------- showtime cancelled --> REFUNDING
 * RELEASED ---------- payment.succeeded --> REFUNDING -- payment.refunded --> COMPENSATED
 * </pre>
 */
@Component
class BookingSaga {

  private static final Logger log = LoggerFactory.getLogger(BookingSaga.class);

  /** No 0/O or 1/I, so a code can be read aloud at the counter. */
  private static final String TICKET_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

  private final SecureRandom random = new SecureRandom();
  private final BookingRepository bookings;
  private final SeatRepository seats;
  private final Outbox outbox;
  private final BookingMetrics metrics;

  BookingSaga(
      BookingRepository bookings, SeatRepository seats, Outbox outbox, BookingMetrics metrics) {
    this.bookings = bookings;
    this.seats = seats;
    this.outbox = outbox;
    this.metrics = metrics;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public void start(Booking booking) {
    outbox.add(
        Events.PAYMENT_CREATE,
        booking.id(),
        new Events.PaymentCreate(
            booking.id(), booking.userId(), booking.totalAmount(), booking.expiresAt()));
    moved(booking, Status.PENDING_PAYMENT);
  }

  /**
   * Paying for a booking that is still pending always wins, even just after its deadline: the seats
   * are still held. Once they are released, the only correct answer is a refund.
   */
  @Transactional
  public void paymentSucceeded(UUID bookingId) {
    Booking booking = lock(bookingId);
    switch (booking.sagaState()) {
      case AWAITING_PAYMENT -> confirm(booking);
      case RELEASED -> {
        log.warn("Payment for booking {} arrived after its seats were released", bookingId);
        bookings.update(bookingId, booking.status(), SagaState.REFUNDING);
        outbox.add(Events.PAYMENT_REFUND, bookingId, new Events.BookingReference(bookingId));
        metrics.compensation();
      }
      case COMPLETED, REFUNDING, COMPENSATED ->
          log.info("Ignored payment.succeeded for booking {}: already handled", bookingId);
    }
  }

  @Transactional
  public void paymentFailed(UUID bookingId) {
    Booking booking = lock(bookingId);
    if (booking.sagaState() == SagaState.AWAITING_PAYMENT) {
      seats.release(bookingId);
      bookings.update(bookingId, Status.PAYMENT_FAILED, SagaState.RELEASED);
      moved(booking, Status.PAYMENT_FAILED);
    }
  }

  @Transactional
  public void paymentRefunded(UUID bookingId) {
    Booking booking = lock(bookingId);
    if (booking.sagaState() == SagaState.REFUNDING) {
      bookings.update(bookingId, booking.status(), SagaState.COMPENSATED);
      log.info("Booking {} is compensated", bookingId);
    }
  }

  /** Releases one overdue booking. Returns false when there is none left. */
  @Transactional
  public boolean expireNext() {
    Optional<UUID> expired = bookings.lockNextExpired();
    expired.ifPresent(id -> {
      seats.release(id);
      bookings.update(id, Status.EXPIRED, SagaState.RELEASED);
      outbox.add(Events.PAYMENT_CANCEL, id, new Events.BookingReference(id));
      moved(lock(id), Status.EXPIRED);
    });
    return expired.isPresent();
  }

  /**
   * Undoes every booking of a cancelled showtime in the caller's transaction. Unpaid ones are
   * released and their payment cancelled; a payment that still gets through is refunded by {@link
   * #paymentSucceeded}. Paid ones are refunded and the customer is told.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void showtimeCancelled(UUID showtimeId) {
    if (!seats.cancelShowtime(showtimeId)) {
      // Retried, then dead-lettered: the showtime should have arrived first.
      throw new IllegalStateException("Showtime does not exist: " + showtimeId);
    }
    List<UUID> active = bookings.lockActive(showtimeId);
    for (UUID id : active) {
      Booking booking = lock(id);
      seats.release(id);
      if (booking.sagaState() == SagaState.AWAITING_PAYMENT) {
        bookings.update(id, Status.CANCELLED, SagaState.RELEASED);
        outbox.add(Events.PAYMENT_CANCEL, id, new Events.BookingReference(id));
      } else {
        bookings.update(id, Status.CANCELLED, SagaState.REFUNDING);
        outbox.add(Events.PAYMENT_REFUND, id, new Events.BookingReference(id));
        outbox.add(Events.BOOKING_CANCELLED, id, cancelled(booking));
        metrics.compensation();
      }
      moved(booking, Status.CANCELLED);
    }
    log.info("Showtime {} is cancelled; undid {} bookings", showtimeId, active.size());
  }

  private static Events.BookingCancelled cancelled(Booking booking) {
    return new Events.BookingCancelled(
        booking.id(),
        booking.userEmail(),
        booking.ticketCode(),
        booking.movieTitle(),
        booking.cinemaName(),
        booking.roomName(),
        booking.startsAt(),
        booking.seats().stream().map(Booking.Seat::label).toList(),
        booking.totalAmount());
  }

  private void confirm(Booking booking) {
    String ticketCode = newTicketCode();
    seats.markBooked(booking.id());
    bookings.confirm(booking.id(), ticketCode);
    outbox.add(
        Events.BOOKING_CONFIRMED,
        booking.id(),
        new Events.BookingConfirmed(
            booking.id(),
            booking.userEmail(),
            ticketCode,
            booking.movieTitle(),
            booking.cinemaName(),
            booking.roomName(),
            booking.startsAt(),
            booking.seats().stream().map(Booking.Seat::label).toList(),
            booking.totalAmount()));
    moved(booking, Status.CONFIRMED);
  }

  private Booking lock(UUID id) {
    return bookings
        .lock(id)
        .orElseThrow(() -> new IllegalStateException("Booking does not exist: " + id));
  }

  private void moved(Booking booking, Status status) {
    log.info("Booking {} is {}", booking.id(), status);
    metrics.entered(status);
  }

  private String newTicketCode() {
    var code = new StringBuilder(10);
    random
        .ints(10, 0, TICKET_ALPHABET.length())
        .forEach(i -> code.append(TICKET_ALPHABET.charAt(i)));
    return code.toString();
  }
}
