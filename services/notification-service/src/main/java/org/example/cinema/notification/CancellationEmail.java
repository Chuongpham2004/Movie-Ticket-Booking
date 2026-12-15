package org.example.cinema.notification;

import java.text.NumberFormat;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Payload of {@code booking.cancelled}, and the email made from it. */
record CancellationEmail(
    UUID bookingId,
    String email,
    String ticketCode,
    String movieTitle,
    String cinemaName,
    String roomName,
    Instant startsAt,
    List<String> seats,
    long refundAmount)
    implements Email {

  static final String TABLE = "cancellation_email";

  @Override
  public String table() {
    return TABLE;
  }

  @Override
  public String subject() {
    return "Suất chiếu đã bị hủy: " + movieTitle.replaceAll("\\R", " ");
  }

  @Override
  public String body() {
    return """
    Rất tiếc, suất chiếu bạn đã đặt vé đã bị hủy.

    Mã vé:      %s
    Phim:       %s
    Rạp:        %s, %s
    Suất chiếu: %s
    Ghế:        %s

    Chúng tôi hoàn lại toàn bộ %s đ theo phương thức bạn đã thanh toán.
    Mong được đón bạn ở một suất chiếu khác.
    """
        .formatted(
            ticketCode,
            movieTitle,
            cinemaName,
            roomName,
            Email.TIME.format(startsAt),
            String.join(", ", seats),
            NumberFormat.getIntegerInstance(Locale.forLanguageTag("vi-VN")).format(refundAmount));
  }
}
