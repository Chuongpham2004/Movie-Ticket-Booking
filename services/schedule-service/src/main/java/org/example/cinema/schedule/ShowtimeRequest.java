package org.example.cinema.schedule;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ShowtimeRequest(
    @NotNull UUID movieId,
    @NotNull UUID roomId,
    @NotNull @Future Instant startsAt,
    @NotEmpty Map<String, @NotNull @Min(1_000) @Max(10_000_000) Long> prices) {}
