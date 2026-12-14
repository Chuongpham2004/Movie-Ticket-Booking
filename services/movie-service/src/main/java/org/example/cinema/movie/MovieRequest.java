package org.example.cinema.movie;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
    @NotEmpty Set<@NotBlank String> genres) {}
