package com.faforever.client.api;

import com.faforever.client.config.ClientProperties;
import com.github.jasminb.jsonapi.ResourceConverter;
import com.google.common.eventbus.EventBus;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.boot.autoconfigure.http.HttpMessageConverters;
import org.springframework.boot.web.client.RestTemplateBuilder;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Sends the request to a real HTTP server, because what matters is how it looks on the wire. */
public class ChangePasswordRequestTest {

  private final AtomicReference<String> contentType = new AtomicReference<>();
  private final AtomicReference<String> body = new AtomicReference<>();
  private HttpServer server;

  @Before
  public void setUp() throws Exception {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/oauth/token", exchange -> {
      byte[] token = "{\"access_token\":\"t\",\"token_type\":\"bearer\",\"expires_in\":3600}".getBytes(UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, token.length);
      exchange.getResponseBody().write(token);
      exchange.close();
    });
    server.createContext("/users/changePassword", exchange -> {
      contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
      body.set(new String(exchange.getRequestBody().readAllBytes(), UTF_8));
      exchange.sendResponseHeaders(200, -1);
      exchange.close();
    });
    server.start();
  }

  @After
  public void tearDown() {
    server.stop(0);
  }

  @Test
  public void changePasswordSendsFormFields() {
    ClientProperties properties = new ClientProperties();
    properties.getApi().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
    properties.getApi().setClientId("id");
    properties.getApi().setClientSecret("secret");
    JsonApiMessageConverter converter = new JsonApiMessageConverter(new ResourceConverter());
    // Spring Boot's builder comes with these converters
    RestTemplateBuilder builder = new RestTemplateBuilder().messageConverters(new HttpMessageConverters().getConverters());
    FafApiAccessorImpl instance = new FafApiAccessorImpl(new EventBus(), builder, properties,
        converter, new JsonApiErrorHandler(converter));
    instance.afterPropertiesSet();
    instance.authorize(1, "junit", "password");

    instance.changePassword("junit", "oldhash", "newhash");

    assertTrue(contentType.get(), contentType.get().startsWith("application/x-www-form-urlencoded"));
    assertEquals("currentPassword=oldhash&newPassword=newhash", body.get());
  }
}
