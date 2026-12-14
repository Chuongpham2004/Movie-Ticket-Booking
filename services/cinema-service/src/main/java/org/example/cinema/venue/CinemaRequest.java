package org.example.cinema.venue;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CinemaRequest(
    @NotBlank @Size(max = 100) String name,
    @NotBlank @Size(max = 300) String address,
    @NotBlank @Size(max = 100) String city) {}
