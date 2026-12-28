package ch.micheljung.fxwindow;

import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

/**
 * Uses the window macOS draws itself: close, minimize and zoom buttons on the left, full screen, shadow, resizing.
 */
public class MacStage {

  private MacStage() {
  }

  static void configure(Stage stage, WindowController controller) {
    controller.controlBox.setVisible(false);
    controller.controlBox.setManaged(false);

    // Otherwise a new window opened while the main one is full screen becomes a full screen tab
    disableWindowTabbing();

    // Like other Mac apps: no message when entering full screen, and Escape stays free for closing dialogs
    stage.setFullScreenExitHint("");
    stage.setFullScreenExitKeyCombination(KeyCombination.NO_MATCH);

    stage.addEventHandler(WindowEvent.WINDOW_SHOWN, event -> blendTitleBars());
  }

  private static void disableWindowTabbing() {
    try {
      send(objcClass("NSWindow"), "setAllowsAutomaticWindowTabbing:", 0);
    } catch (LinkageError | RuntimeException e) {
      // Only the tabbing preference is lost
    }
  }

  /** Gives title bars the background colour of the client's dark theme. */
  private static void blendTitleBars() {
    try {
      Pointer darkAqua = send(objcClass("NSString"), "stringWithUTF8String:", "NSAppearanceNameDarkAqua");
      send(application(), "setAppearance:", send(objcClass("NSAppearance"), "appearanceNamed:", darkAqua));

      double grey = 0x21 / 255d;
      Pointer background = send(objcClass("NSColor"), "colorWithSRGBRed:green:blue:alpha:", grey, grey, grey, 1d);
      Pointer windows = send(application(), "windows");
      for (long i = 0; i < Pointer.nativeValue(send(windows, "count")); i++) {
        Pointer window = send(windows, "objectAtIndex:", i);
        boolean hasTitleBar = (Pointer.nativeValue(send(window, "styleMask")) & 1) != 0;
        if (hasTitleBar) {
          send(window, "setTitlebarAppearsTransparent:", 1);
          send(window, "setBackgroundColor:", background);
        }
      }
    } catch (LinkageError | RuntimeException e) {
      // Only the colour of the title bar is lost
    }
  }

  public static Pointer application() {
    return send(objcClass("NSApplication"), "sharedApplication");
  }

  public static Pointer objcClass(String name) {
    return objc().getFunction("objc_getClass").invokePointer(new Object[]{name});
  }

  /** Calls an Objective-C method. Must run on the JavaFX application thread, which is the main thread on macOS. */
  public static Pointer send(Pointer receiver, String selector, Object... arguments) {
    Object[] all = new Object[arguments.length + 2];
    all[0] = receiver;
    all[1] = objc().getFunction("sel_registerName").invokePointer(new Object[]{selector});
    System.arraycopy(arguments, 0, all, 2, arguments.length);
    return objc().getFunction("objc_msgSend").invokePointer(all);
  }

  private static NativeLibrary objc() {
    return NativeLibrary.getInstance("objc.A");
  }
}
