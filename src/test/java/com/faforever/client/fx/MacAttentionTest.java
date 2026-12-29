package com.faforever.client.fx;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MacAttentionTest {

  @Test
  void theGameInFrontIsRecognised() {
    assertTrue(MacAttention.isGame("\"Open Annihilation\" ASN:0x0-0x1: (in front)"));
    assertTrue(MacAttention.isGame("\"open-annihilation\" ASN:0x0-0x1: (in front)"));
    assertFalse(MacAttention.isGame("\"Safari\" ASN:0x0-0x1: (in front)"));
    assertFalse(MacAttention.isGame(""));
  }

  @Test
  void textsAreNotPartOfTheScript() {
    List<String> command = MacAttention.notificationCommand("TAF", "\" & do shell script \"x");
    assertEquals("\" & do shell script \"x", command.get(command.size() - 1));
    assertTrue(command.subList(0, command.size() - 1).stream().noneMatch(part -> part.contains("do shell")));
  }
}
