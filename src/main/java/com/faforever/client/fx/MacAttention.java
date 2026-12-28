package com.faforever.client.fx;

import com.faforever.client.fa.relay.event.GameFullEvent;
import com.faforever.client.game.MyGameStartingEvent;
import com.faforever.client.i18n.I18n;
import com.faforever.client.preferences.PreferencesService;
import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import com.sun.jna.Function;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import javafx.application.Platform;
import javafx.stage.Window;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Calls the player back on macOS when their game is full or starts: the icon bounces in the Dock and a notification is
 * shown. Nothing happens while the player is already looking at TAF or at the game.
 *
 * <p>Windows flashes the taskbar for this, which {@link PlatformService} cannot do elsewhere.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class MacAttention implements InitializingBean {

  private final EventBus eventBus;
  private final ExecutorService executorService;
  private final I18n i18n;
  private final PreferencesService preferencesService;

  @Override
  public void afterPropertiesSet() {
    eventBus.register(this);
  }

  @Subscribe
  public void onGameFull(GameFullEvent event) {
    call("game.full");
  }

  @Subscribe
  public void onMyGameStarting(MyGameStartingEvent event) {
    call("game.starting");
  }

  private void call(String messageKey) {
    if (!com.sun.jna.Platform.isMac()) {
      return;
    }
    executorService.execute(() -> {
      if (isGame(frontApplication())) {
        return;
      }
      Platform.runLater(() -> {
        // The main window or the detached game room
        if (Window.getWindows().stream().anyMatch(Window::isFocused)) {
          return;
        }
        bounceDockIcon();
        if (preferencesService.getPreferences().getNotification().isTransientNotificationsEnabled()) {
          String message = i18n.get(messageKey);
          executorService.execute(() -> run(notificationCommand("TAF", message)));
        }
      });
    });
  }

  /** @param frontApplication what {@code lsappinfo} says about the application in front */
  static boolean isGame(String frontApplication) {
    String name = frontApplication.toLowerCase(Locale.ROOT);
    return name.contains("open annihilation") || name.contains("open-annihilation");
  }

  /** The texts are passed as arguments, so that nothing in them is read as AppleScript. */
  static List<String> notificationCommand(String title, String message) {
    return List.of("/usr/bin/osascript",
        "-e", "on run argv",
        "-e", "display notification (item 2 of argv) with title (item 1 of argv) sound name \"Glass\"",
        "-e", "end run",
        title, message);
  }

  private String frontApplication() {
    String front = run(List.of("/usr/bin/lsappinfo", "front")).trim();
    return front.isEmpty() ? "" : run(List.of("/usr/bin/lsappinfo", "info", "-only", "name", front));
  }

  private static String run(List<String> command) {
    try {
      Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
      if (!process.waitFor(5, TimeUnit.SECONDS)) {
        process.destroyForcibly();
        return "";
      }
      return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      log.warn("Could not run {}", command.get(0), e);
      return "";
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return "";
    }
  }

  /**
   * {@code [NSApp requestUserAttention: NSCriticalRequest]}: bounces until TAF is brought to the front. Asked of
   * AppKit directly, as AWT is headless here and has no Taskbar. Must be called on the JavaFX application thread,
   * which is the main thread.
   */
  static void bounceDockIcon() {
    try {
      Function getClass = Function.getFunction("objc", "objc_getClass");
      Function selector = Function.getFunction("objc", "sel_registerName");
      Function send = Function.getFunction("objc", "objc_msgSend");
      Pointer application = (Pointer) send.invoke(Pointer.class, new Object[]{
          getClass.invoke(Pointer.class, new Object[]{"NSApplication"}),
          selector.invoke(Pointer.class, new Object[]{"sharedApplication"})});
      send.invoke(NativeLong.class, new Object[]{
          application, selector.invoke(Pointer.class, new Object[]{"requestUserAttention:"}), new NativeLong(0)});
    } catch (UnsatisfiedLinkError e) {
      log.warn("Could not bounce the Dock icon", e);
    }
  }
}
