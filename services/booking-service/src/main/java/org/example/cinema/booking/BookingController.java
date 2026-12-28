package org.example.cinema.booking;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class BookingController {

    private final BookingService bookings;

    BookingController(BookingService bookings) {
        this.bookings = bookings;
    }

    record BookingRequest(
            @NotNull UUID showtimeId, @NotEmpty @Size(max = 8) Set<@NotNull UUID> seatIds) {
    }

    record BookingView(
            UUID id,
            UUID showtimeId,
            String movieTitle,
            String cinemaName,
            String roomName,
            Instant startsAt,
            Booking.Status status,
            Booking.Refund refund,
            long totalAmount,
            String ticketCode,
            Instant expiresAt,
            Instant createdAt,
            List<Booking.Seat> seats
    ) {

        static BookingView of(Booking b) {
            return new BookingView(
                    b.id(),
                    b.showtimeId(),
                    b.movieTitle(),
                    b.cinemaName(),
                    b.roomName(),
                    b.startsAt(),
                    b.status(),
                    b.refund(),
                    b.totalAmount(),
                    b.ticketCode(),
                    b.expiresAt(),
                    b.createdAt(),
                    b.seats());
        }
    }

    record SeatView(UUID seatId, String label, String type, long price, boolean available) {
    }

    @GetMapping("/showtimes/{id}/seats")
    List<SeatView> seats(@PathVariable UUID id) {
        return bookings.seats(id).stream()
                .map(s -> new SeatView(s.seatId(), s.label(), s.type(), s.price(), s.available()))
                .toList();
    }

    @PostMapping("/bookings")
    ResponseEntity<BookingView> create(
            @AuthenticationPrincipal Jwt user,
            @RequestHeader("Idempotency-Key") @Pattern(regexp = "[A-Za-z0-9_-]{8,64}") String key,
            @Valid @RequestBody BookingRequest request) {
        Booking booking =
                bookings.create(
                        userId(user),
                        user.getClaimAsString("email"),
                        key,
                        request.showtimeId(),
                        request.seatIds());
        return ResponseEntity.created(URI.create("/api/v1/bookings/" + booking.id()))
                .body(BookingView.of(booking));
    }

    @GetMapping("/bookings")
    List<BookingView> list(@AuthenticationPrincipal Jwt user) {
        return bookings.list(userId(user)).stream().map(BookingView::of).toList();
    }

    @GetMapping("/bookings/{id}")
    BookingView get(@AuthenticationPrincipal Jwt user, @PathVariable UUID id) {
        return BookingView.of(bookings.get(userId(user), id));
    }

    @GetMapping("/bookings/search/{id}")
    BookingView getId(@AuthenticationPrincipal Jwt user, @PathVariable UUID id) {
        return BookingView.of(bookings.get(userId(user), id));
    }

    private static UUID userId(Jwt user) {
        return UUID.fromString(user.getSubject());
    }
}
