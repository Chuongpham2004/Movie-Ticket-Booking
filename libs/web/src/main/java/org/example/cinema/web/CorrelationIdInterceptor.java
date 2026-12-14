package org.example.cinema.web;

import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/** Passes the current correlation ID on to the service being called. */
public class CorrelationIdInterceptor implements ClientHttpRequestInterceptor {

  @Override
  public ClientHttpResponse intercept(
      HttpRequest request, byte[] body, ClientHttpRequestExecution execution) throws IOException {
    String id = MDC.get(CorrelationId.MDC_KEY);
    if (id != null) {
      request.getHeaders().set(CorrelationId.HEADER, id);
    }
    return execution.execute(request, body);
  }
}
