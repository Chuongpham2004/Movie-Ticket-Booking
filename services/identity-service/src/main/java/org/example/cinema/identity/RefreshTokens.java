package org.example.cinema.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Single-use refresh tokens. Using one twice means it was copied, so its whole family is revoked.
 */
@Component
class RefreshTokens {

  private static final Logger log = LoggerFactory.getLogger(RefreshTokens.class);

  private final SecureRandom random = new SecureRandom();
  private final JdbcClient jdbc;
  private final TransactionTemplate transaction;
  private final IdentityProperties properties;

  RefreshTokens(
      JdbcClient jdbc, PlatformTransactionManager transactions, IdentityProperties properties) {
    this.jdbc = jdbc;
    this.transaction = new TransactionTemplate(transactions);
    this.properties = properties;
  }

  record Rotated(UUID userId, String newToken) {}

  private record Owner(UUID userId, UUID familyId) {}

  String issue(UUID userId) {
    return insert(userId, UUID.randomUUID());
  }

  Optional<Rotated> rotate(String token) {
    Optional<Rotated> rotated =
        transaction.execute(status ->
            jdbc.sql(
                    """
                    UPDATE refresh_token SET used_at = now()
                    WHERE token_hash = ? AND used_at IS NULL AND revoked_at IS NULL
                      AND expires_at > now()
                    RETURNING user_id, family_id
                    """)
                .param(hash(token))
                .query(Owner.class)
                .optional()
                .map(o -> new Rotated(o.userId(), insert(o.userId(), o.familyId()))));
    if (rotated.isEmpty() && revokeFamily(token, "AND used_at IS NOT NULL") > 0) {
      log.warn("A refresh token was used twice; its family is revoked");
    }
    return rotated;
  }

  void revoke(String token) {
    revokeFamily(token, "");
  }

  @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT1M")
  void deleteExpired() {
    jdbc.sql("DELETE FROM refresh_token WHERE expires_at < now()").update();
  }

  private int revokeFamily(String token, String condition) {
    return jdbc.sql(
            """
            UPDATE refresh_token SET revoked_at = now()
            WHERE revoked_at IS NULL AND family_id =
                (SELECT family_id FROM refresh_token WHERE token_hash = ? %s)
            """
                .formatted(condition))
        .param(hash(token))
        .update();
  }

  private String insert(UUID userId, UUID familyId) {
    byte[] bytes = new byte[32];
    random.nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    jdbc.sql(
            "INSERT INTO refresh_token (token_hash, family_id, user_id, expires_at) VALUES (?, ?, ?, ?)")
        .params(
            hash(token),
            familyId,
            userId,
            Instant.now().plus(properties.refreshTokenTtl()).atOffset(ZoneOffset.UTC))
        .update();
    return token;
  }

  private static String hash(String token) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }
}
