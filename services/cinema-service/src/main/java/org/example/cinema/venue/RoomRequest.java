package org.example.cinema.venue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record RoomRequest(
    @NotBlank @Size(max = 50) String name,
    @NotEmpty @Size(max = 26) List<@Valid @NotNull Row> rows) {

  /** Seats are numbered from 1 to {@code seats}. */
  public record Row(
      @NotNull @Pattern(regexp = "[A-Z]") String label,
      @NotNull @Min(1) @Max(40) Integer seats,
      @NotNull SeatType type) {}
}
