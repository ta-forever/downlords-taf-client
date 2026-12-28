package com.faforever.client.util;

import org.junit.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.hamcrest.Matchers.startsWith;

public class ClientUserAgentTest {

  @Test
  public void containsVersionArchitectureAndOs() {
    assertThat(ClientUserAgent.format("v2026.12.28", "AMD64", "Windows 11"),
        is("downlords-faf-client/2026.12.28 amd64 Windows 11"));
    assertThat(ClientUserAgent.format("2026.12.28", "aarch64", "Mac OS X"),
        is("downlords-faf-client/2026.12.28 arm64 Mac OS X"));
    assertThat(ClientUserAgent.format("2026.12.28", "x86_64", "Linux"),
        is("downlords-faf-client/2026.12.28 amd64 Linux"));
  }

  @Test
  public void neverExceedsDatabaseColumn() {
    String userAgent = ClientUserAgent.format("2026.12.28-rc1", "amd64", "Windows Server 2022");
    assertThat(userAgent, is("downlords-faf-client/2026.12.28-rc1 amd64 Windows"));
    assertThat(userAgent.length(), lessThanOrEqualTo(ClientUserAgent.MAX_LENGTH));
  }

  @Test
  public void createWorksOnThisMachine() {
    String userAgent = ClientUserAgent.create("2026.12.28");
    System.out.println("User agent: " + userAgent);
    assertThat(userAgent, startsWith("downlords-faf-client/2026.12.28 "));
    assertThat(userAgent.length(), lessThanOrEqualTo(ClientUserAgent.MAX_LENGTH));
  }
}
