package org.example.cinema.notification;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Payload of {@code booking.confirmed}, and the email made from it. */
record TicketEmail(
    UUID bookingId,
    String email,
    String ticketCode,
    String movieTitle,
    String cinemaName,
    String roomName,
    Instant startsAt,
    List<String> seats,
    long totalAmount) {

  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
          .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

  String subject() {
    return "Vé xem phim của bạn: " + movieTitle.replaceAll("\\R", " ");
  }

  String body() {
    return """
    Cảm ơn bạn đã đặt vé.

    Mã vé:      %s
    Phim:       %s
    Rạp:        %s, %s
    Suất chiếu: %s
    Ghế:        %s
    Tổng tiền:  %s đ

    Vui lòng đưa mã vé cho nhân viên khi vào rạp.
    """
        .formatted(
            ticketCode,
            movieTitle,
            cinemaName,
            roomName,
            TIME.format(startsAt),
            String.join(", ", seats),
            NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(totalAmount));
  }
}
