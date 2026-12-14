package org.example.cinema.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Checks events against contracts/events. Gradle runs tests from the module's directory. */
public final class EventContracts {

  private EventContracts() {}

  public static void assertValid(String type, String event) {
    try {
      String contract = Files.readString(Path.of("../../contracts/events/" + type + ".v1.json"));
      var errors =
          SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12)
              .getSchema(contract)
              .validate(event, InputFormat.JSON);
      assertThat(errors).as("%s contract", type).isEmpty();
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
  }
}
