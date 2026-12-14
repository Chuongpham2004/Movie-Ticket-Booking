package org.example.cinema.identity;

import java.util.UUID;

record User(UUID id, String email, String passwordHash, String fullName, Role role) {

  enum Role {
    USER,
    ADMIN
  }
}
