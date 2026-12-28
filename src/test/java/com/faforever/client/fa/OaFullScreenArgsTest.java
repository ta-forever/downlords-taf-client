package com.faforever.client.fa;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class OaFullScreenArgsTest {

  @Test
  public void asksForFullScreen() {
    assertEquals("-df", TotalAnnihilationService.withFullScreen(""));
    assertEquals("-df", TotalAnnihilationService.withFullScreen(null));
    assertEquals("--mute -df", TotalAnnihilationService.withFullScreen("--mute"));
  }

  @Test
  public void keepsThePlayersChoice() {
    assertEquals("-d", TotalAnnihilationService.withFullScreen("-d"));
    assertEquals("--mute -df", TotalAnnihilationService.withFullScreen("--mute -df"));
  }
}
