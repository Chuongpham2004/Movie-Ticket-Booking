package org.example.cinema.identity;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class UserRepository {

  private final JdbcClient jdbc;

  UserRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** Returns false when the email is already registered. */
  boolean insert(User user) {
    return jdbc.sql(
                """
                INSERT INTO app_user (id, email, password_hash, full_name, role)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT (email) DO NOTHING
                """)
            .params(
                user.id(), user.email(), user.passwordHash(), user.fullName(), user.role().name())
            .update()
        == 1;
  }

  Optional<User> findByEmail(String email) {
    return jdbc.sql("SELECT * FROM app_user WHERE email = ?")
        .param(email)
        .query(User.class)
        .optional();
  }

  Optional<User> findById(UUID id) {
    return jdbc.sql("SELECT * FROM app_user WHERE id = ?").param(id).query(User.class).optional();
  }
}
