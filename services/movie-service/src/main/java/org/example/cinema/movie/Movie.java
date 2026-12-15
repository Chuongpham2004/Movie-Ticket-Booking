package org.example.cinema.movie;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record Movie(
    UUID id,
    String title,
    String description,
    int durationMinutes,
    AgeRating ageRating,
    LocalDate releaseDate,
    MovieStatus status,
    List<String> genres,
    String posterUrl,
    String trailerUrl) {}
