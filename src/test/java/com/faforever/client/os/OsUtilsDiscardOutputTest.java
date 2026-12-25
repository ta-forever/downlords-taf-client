package com.faforever.client.os;

import org.junit.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Regression: TA froze under Wine because the client never read talauncher's stderr, whose 64 KB pipe filled up.
 */
public class OsUtilsDiscardOutputTest {

  /** Child process: writes far more than any pipe buffer to both streams, then exits with 7. */
  public static class Chatty {
    public static void main(String[] args) {
      byte[] block = new byte[1024];
      for (int i = 0; i < 1024; i++) {
        System.err.write(block, 0, block.length);
        System.out.write(block, 0, block.length);
      }
      System.err.flush();
      System.out.flush();
      System.exit(7);
    }
  }

  private static ProcessBuilder chatty() throws Exception {
    Path classes = Paths.get(OsUtilsDiscardOutputTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    return new ProcessBuilder(Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
        "-cp", classes.toString(), Chatty.class.getName());
  }

  @Test
  public void chattyProcessRunsToItsEnd() throws Exception {
    Process process = OsUtils.startDiscardingOutput(chatty());
    try {
      assertTrue("child blocked on its output", process.waitFor(30, TimeUnit.SECONDS));
      assertEquals(7, process.exitValue());
    } finally {
      process.destroyForcibly();
    }
  }

  /** Control: shows that the child does block when its pipes are left unread, so the test above means something. */
  @Test
  public void unreadPipesBlockTheProcess() throws Exception {
    Process process = chatty().start();
    try {
      assertFalse(process.waitFor(5, TimeUnit.SECONDS));
    } finally {
      process.destroyForcibly();
    }
  }
}
