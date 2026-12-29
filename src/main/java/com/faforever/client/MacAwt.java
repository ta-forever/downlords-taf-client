package com.faforever.client;

import javafx.application.Platform;
import lombok.extern.slf4j.Slf4j;

import java.awt.image.BufferedImage;

/**
 * Loads AWT at a moment of our choosing on macOS.
 *
 * <p>Spring Boot makes AWT headless. The first time headless AWT is used, to draw the badge on the application icon
 * for instance, it detaches the main thread from the JVM. That is the JavaFX application thread, which comes back as
 * "AppKit Thread" without a class loader: from then on no FXML file could be loaded, so dialogs and views silently
 * failed to open. AWT does this only once, so it is done at startup and the thread is put right again.
 */
@Slf4j
final class MacAwt {

  private MacAwt() {
  }

  /** Must be called on the JavaFX application thread. */
  static void loadNow() {
    Thread thread = Thread.currentThread();
    String name = thread.getName();
    ClassLoader classLoader = thread.getContextClassLoader();
    try {
      new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics().dispose();
    } catch (LinkageError | RuntimeException e) {
      log.warn("Could not load AWT", e);
    }
    // AWT finishes loading on this same thread, once the current event has been handled
    Platform.runLater(() -> restore(name, classLoader));
  }

  private static void restore(String name, ClassLoader classLoader) {
    Thread thread = Thread.currentThread();
    log.info("JavaFX thread after loading AWT: '{}', class loader {}", thread.getName(),
        thread.getContextClassLoader() == null ? "missing" : "present");
    thread.setName(name);
    thread.setContextClassLoader(classLoader);
    // Without this, a failure in an event handler is only written to a console that nobody sees
    thread.setUncaughtExceptionHandler((t, e) -> log.error("Uncaught exception on the JavaFX thread", e));
  }
}
