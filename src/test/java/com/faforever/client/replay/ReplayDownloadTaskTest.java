package com.faforever.client.replay;

import com.faforever.client.config.ClientProperties;
import com.faforever.client.i18n.I18n;
import com.faforever.client.io.DownloadService;
import com.faforever.client.test.AbstractPlainJavaFxTest;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Replays are served from a public bucket that allows anonymous reads but not listing, so a Replay
 * that isn't archived yet answers 403 rather than 404 (issue #37). Both must surface as
 * FileNotFoundException, which callers show as "not available yet, try again later".
 */
public class ReplayDownloadTaskTest extends AbstractPlainJavaFxTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private HttpServer server;
  private String base;

  @Before
  public void setUp() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/forbidden.zip", exchange -> {
      exchange.sendResponseHeaders(403, -1);
      exchange.close();
    });
    server.createContext("/missing.zip", exchange -> {
      exchange.sendResponseHeaders(404, -1);
      exchange.close();
    });
    server.createContext("/redirect-to-forbidden", exchange -> {
      exchange.getResponseHeaders().add("Location", base + "/forbidden.zip");
      exchange.sendResponseHeaders(302, -1);
      exchange.close();
    });
    byte[] zip = zipOf("42.tad", "demo-bytes");
    server.createContext("/ok.zip", exchange -> {
      exchange.getResponseHeaders().add("Content-Type", "application/zip");
      exchange.sendResponseHeaders(200, zip.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(zip);
      }
    });
    server.start();
    base = "http://127.0.0.1:" + server.getAddress().getPort();
  }

  @After
  public void tearDown() {
    server.stop(0);
  }

  private ReplayDownloadTask task(String path) throws Exception {
    return new ReplayDownloadTask(mock(I18n.class), new ClientProperties(), mock(DownloadService.class))
        .setReplayId("42")
        .setReplayUrl(new URL(base + path))
        .setDownloadPath(folder.getRoot().toPath().resolve("42.tad"));
  }

  @Test
  public void forbiddenIsNotAvailableYet() throws Exception {
    ReplayDownloadTask task = task("/forbidden.zip");
    FileNotFoundException e = assertThrows(FileNotFoundException.class, task::call);
    assertThat(e.getMessage(), containsString("HTTP 403"));
  }

  @Test
  public void notFoundIsNotAvailableYet() throws Exception {
    ReplayDownloadTask task = task("/missing.zip");
    FileNotFoundException e = assertThrows(FileNotFoundException.class, task::call);
    assertThat(e.getMessage(), containsString("HTTP 404"));
  }

  @Test
  public void forbiddenAfterRedirectIsNotAvailableYet() throws Exception {
    ReplayDownloadTask task = task("/redirect-to-forbidden");
    assertThrows(FileNotFoundException.class, task::call);
  }

  @Test
  public void availableReplayIsUnzipped() throws Exception {
    Path result = task("/ok.zip").call();
    assertThat(Files.readString(result, StandardCharsets.UTF_8), is("demo-bytes"));
  }

  private static byte[] zipOf(String name, String content) throws Exception {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry(name));
      zip.write(content.getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }
    return bytes.toByteArray();
  }
}
