package org.example.cinema.identity;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.example.cinema.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
class AuthService {

  /** BCrypt ignores everything after this many bytes. */
  private static final int MAX_PASSWORD_BYTES = 72;

  private final UserRepository users;
  private final RefreshTokens refreshTokens;
  private final PasswordEncoder passwords;
  private final JwtEncoder jwt;
  private final IdentityProperties properties;
  private final String unknownUserHash;

  AuthService(
      UserRepository users,
      RefreshTokens refreshTokens,
      PasswordEncoder passwords,
      JwtEncoder jwt,
      IdentityProperties properties) {
    this.users = users;
    this.refreshTokens = refreshTokens;
    this.passwords = passwords;
    this.jwt = jwt;
    this.properties = properties;
    this.unknownUserHash = passwords.encode(UUID.randomUUID().toString());
  }

  record Tokens(String accessToken, String tokenType, long expiresIn, String refreshToken) {}

  User register(String email, String password, String fullName, User.Role role) {
    if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
      throw ApiException.unprocessable("PASSWORD_TOO_LONG", "Password is longer than 72 bytes");
    }
    var user =
        new User(
            UUID.randomUUID(),
            normalize(email),
            passwords.encode(password),
            fullName.strip(),
            role);
    if (!users.insert(user)) {
      throw ApiException.conflict("EMAIL_TAKEN", "Email is already registered");
    }
    return user;
  }

  Tokens login(String email, String password) {
    var user = users.findByEmail(normalize(email));
    // Always check a hash, so the response time does not reveal which emails exist.
    boolean matches =
        password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES
            && passwords.matches(password, user.map(User::passwordHash).orElse(unknownUserHash));
    if (user.isEmpty() || !matches) {
      throw new ApiException(
          HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Email or password is wrong");
    }
    return tokens(user.get(), refreshTokens.issue(user.get().id()));
  }

  Tokens refresh(String refreshToken) {
    return refreshTokens
        .rotate(refreshToken)
        .flatMap(r -> users.findById(r.userId()).map(user -> tokens(user, r.newToken())))
        .orElseThrow(() ->
            new ApiException(
                HttpStatus.UNAUTHORIZED,
                "INVALID_REFRESH_TOKEN",
                "Refresh token is invalid, expired or already used"));
  }

  void logout(String refreshToken) {
    refreshTokens.revoke(refreshToken);
  }

  User get(UUID id) {
    return users
        .findById(id)
        .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User does not exist"));
  }

  static String normalize(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }

  private Tokens tokens(User user, String refreshToken) {
    Instant now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .id(UUID.randomUUID().toString())
            .issuer(properties.issuer())
            .subject(user.id().toString())
            .issuedAt(now)
            .expiresAt(now.plus(properties.accessTokenTtl()))
            .claim("email", user.email())
            .claim("roles", List.of(user.role().name()))
            .build();
    var header = JwsHeader.with(SignatureAlgorithm.RS256).build();
    String accessToken = jwt.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new Tokens(accessToken, "Bearer", properties.accessTokenTtl().toSeconds(), refreshToken);
  }
}
