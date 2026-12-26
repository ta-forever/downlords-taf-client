package com.faforever.client.main;

import ch.micheljung.fxwindow.MacStage;
import com.faforever.client.i18n.I18n;
import com.sun.glass.events.KeyEvent;
import com.sun.glass.ui.Application;
import com.sun.jna.Pointer;
import javafx.beans.binding.Bindings;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.skin.MenuBarSkin;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Method;
import java.util.Optional;

/** The menu bar at the top of the screen on macOS. */
@Slf4j
class MacMenuBar {

  private final MenuItem help;
  private com.sun.glass.ui.MenuItem settings;

  MacMenuBar(Stage stage, I18n i18n, Runnable onSettings, Runnable onHelp, Runnable onShowLogs) {
    help = item(i18n.get("help.title"), null, onHelp);

    MenuItem fullScreen = item(null, "Ctrl+Shortcut+F", () -> stage.setFullScreen(!stage.isFullScreen()));
    fullScreen.textProperty().bind(Bindings.when(stage.fullScreenProperty())
        .then(i18n.get("mac.menu.exitFullScreen")).otherwise(i18n.get("mac.menu.enterFullScreen")));

    MenuBar menuBar = new MenuBar(
        new Menu(i18n.get("mac.menu.file"), null,
            item(i18n.get("mac.menu.close"), "Shortcut+W", () -> {
              Window window = focusedWindow().orElse(stage);
              window.fireEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSE_REQUEST));
            })),
        new Menu(i18n.get("mac.menu.edit"), null,
            editItem(i18n.get("mac.menu.undo"), KeyCode.Z, false),
            editItem(i18n.get("mac.menu.redo"), KeyCode.Z, true),
            new SeparatorMenuItem(),
            editItem(i18n.get("mac.menu.cut"), KeyCode.X, false),
            editItem(i18n.get("mac.menu.copy"), KeyCode.C, false),
            editItem(i18n.get("mac.menu.paste"), KeyCode.V, false),
            editItem(i18n.get("mac.menu.selectAll"), KeyCode.A, false)),
        new Menu(i18n.get("mac.menu.view"), null, fullScreen),
        new Menu(i18n.get("mac.menu.window"), null,
            item(i18n.get("mac.menu.minimize"), "Shortcut+M", () -> stage.setIconified(true)),
            item(i18n.get("mac.menu.zoom"), null, () -> stage.setMaximized(!stage.isMaximized()))),
        new Menu(i18n.get("mac.menu.help"), null,
            help,
            item(i18n.get("mac.menu.showLogs"), null, onShowLogs)));
    menuBar.setUseSystemMenuBar(true);
    ((Pane) stage.getScene().getRoot()).getChildren().add(menuBar);
    // Keeps the menus when the window is in the Dock or another window is in front
    MenuBarSkin.setDefaultSystemMenuBar(menuBar);

    try {
      completeApplicationMenu(i18n, onSettings);
    } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
      log.warn("Could not complete the macOS application menu", e);
    }
    setLoggedIn(false);
  }

  /** Settings and the links overview are drawn over the main view, which exists only once logged in. */
  void setLoggedIn(boolean loggedIn) {
    help.setDisable(!loggedIn);
    if (settings != null) {
      settings.setEnabled(loggedIn);
    }
  }

  private static MenuItem item(String text, String shortcut, Runnable action) {
    MenuItem item = new MenuItem(text);
    item.setMnemonicParsing(false);
    if (shortcut != null) {
      item.setAccelerator(KeyCombination.valueOf(shortcut));
    }
    item.setOnAction(event -> action.run());
    return item;
  }

  private static Optional<Window> focusedWindow() {
    return Window.getWindows().stream().filter(Window::isFocused).findFirst();
  }

  /** Edits the focused text by sending it the usual shortcut, which every text field and web page understands. */
  private static MenuItem editItem(String text, KeyCode key, boolean shift) {
    return item(text, (shift ? "Shift+" : "") + "Shortcut+" + key, () -> focusedWindow()
        .map(Window::getScene)
        .map(Scene::getFocusOwner)
        .filter(node -> !isShortcutTyped())
        .ifPresent(node -> Event.fireEvent(node, new javafx.scene.input.KeyEvent(
            javafx.scene.input.KeyEvent.KEY_PRESSED, "", "", key, shift, false, false, true))));
  }

  /** When a shortcut is typed, JavaFX gives it to the focused text first, then to the menu: once is enough. */
  private static boolean isShortcutTyped() {
    Pointer event = MacStage.send(MacStage.application(), "currentEvent");
    boolean keyDown = event != null && Pointer.nativeValue(MacStage.send(event, "type")) == 10;
    return keyDown && (Pointer.nativeValue(MacStage.send(event, "modifierFlags")) & 1 << 20) != 0;
  }

  /** JavaFX creates the menu named after the application itself, in English and without settings. */
  private void completeApplicationMenu(I18n i18n, Runnable onSettings) throws ReflectiveOperationException {
    Application application = Application.GetApplication();
    // By reflection, because the class is missing from the JavaFX builds for other systems
    Method getAppleMenu = application.getClass().getMethod("getAppleMenu");
    getAppleMenu.setAccessible(true);
    com.sun.glass.ui.Menu menu = (com.sun.glass.ui.Menu) getAppleMenu.invoke(application);

    String[] titles = {i18n.get("mac.menu.hide"), i18n.get("mac.menu.hideOthers"), i18n.get("mac.menu.showAll"), null,
        i18n.get("mac.menu.quit")};
    Pointer nativeMenu = MacStage.send(
        MacStage.send(MacStage.send(MacStage.application(), "mainMenu"), "itemAtIndex:", 0L), "submenu");
    for (int i = 0; i < titles.length; i++) {
      if (titles[i] != null) {
        Pointer title = MacStage.send(MacStage.objcClass("NSString"), "stringWithUTF8String:", titles[i]);
        MacStage.send(MacStage.send(nativeMenu, "itemAtIndex:", (long) i), "setTitle:", title);
      }
    }

    settings = application.createMenuItem(i18n.get("mac.menu.settings"), new com.sun.glass.ui.MenuItem.Callback() {
      @Override
      public void action() {
        onSettings.run();
      }

      @Override
      public void validate() {
      }
    }, ',', KeyEvent.MODIFIER_COMMAND);
    menu.insert(settings, 0);
    MacStage.send(nativeMenu, "insertItem:atIndex:",
        MacStage.send(MacStage.objcClass("NSMenuItem"), "separatorItem"), 1L);
  }
}
