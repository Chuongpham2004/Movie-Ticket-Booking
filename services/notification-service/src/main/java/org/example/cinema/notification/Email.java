package org.example.cinema.notification;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/** An email made from a booking event. */
interface Email {

  DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy")
          .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

  /** Tables of emails to send; each has at most one email per booking. */
  List<String> TABLES = List.of(TicketEmail.TABLE, CancellationEmail.TABLE);

  String table();

  UUID bookingId();

  String email();

  String subject();

  String body();
}
