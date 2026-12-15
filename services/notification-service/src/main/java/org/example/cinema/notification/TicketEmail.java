package org.example.cinema.notification;

import java.text.NumberFormat;
import java.time.Instant;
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
    long totalAmount)
    implements Email {

  static final String TABLE = "notification";

  @Override
  public String table() {
    return TABLE;
  }

  @Override
  public String subject() {
    return "Vé xem phim của bạn: " + movieTitle.replaceAll("\\R", " ");
  }

  @Override
  public String body() {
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
            Email.TIME.format(startsAt),
            String.join(", ", seats),
            NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(totalAmount));
  }
}
