package org.example.cinema.movie;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Set;

public record MovieRequest(
    @NotBlank @Size(max = 200) String title,
    @NotNull @Size(max = 5000) String description,
    @NotNull @Min(1) @Max(600) Integer durationMinutes,
    @NotNull AgeRating ageRating,
    @NotNull LocalDate releaseDate,
    @NotNull MovieStatus status,
    @NotEmpty Set<@NotBlank String> genres,
    @Size(max = 1000) @Pattern(regexp = POSTER) String posterUrl,
    @Pattern(regexp = TRAILER) String trailerUrl) {

  /** An image on another site, always over HTTPS so the page stays secure. */
  static final String POSTER = "https://[^\\s\"'<>]+";

  /** A YouTube video, which the web app plays in an embedded player. */
  static final String TRAILER =
      "https://(www\\.youtube\\.com/watch\\?v=|youtu\\.be/)[A-Za-z0-9_-]{11}";
}
