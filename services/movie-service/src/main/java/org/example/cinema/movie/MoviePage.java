package org.example.cinema.movie;

import java.util.List;

public record MoviePage(List<Movie> items, int page, int size, long total) {}
