package org.example.cinema.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Creates the first administrator from configuration; changes nothing once the account exists. */
@Component
class AdminAccount implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(AdminAccount.class);

  private final IdentityProperties properties;
  private final UserRepository users;
  private final AuthService auth;

  AdminAccount(IdentityProperties properties, UserRepository users, AuthService auth) {
    this.properties = properties;
    this.users = users;
    this.auth = auth;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!StringUtils.hasText(properties.adminEmail())
        || !StringUtils.hasText(properties.adminPassword())
        || users.findByEmail(AuthService.normalize(properties.adminEmail())).isPresent()) {
      return;
    }
    auth.register(
        properties.adminEmail(), properties.adminPassword(), "Administrator", User.Role.ADMIN);
    log.info("Created the initial administrator account");
  }
}
