package com.faforever.client.fx;

import com.faforever.client.i18n.I18n;
import com.faforever.client.test.AbstractPlainJavaFxTest;
import javafx.embed.swing.SwingFXUtils;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Path;
import javafx.scene.text.Text;
import org.junit.Test;

import javax.imageio.ImageIO;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class ClickableUrlsTest extends AbstractPlainJavaFxTest {

  private static final String FIRST = "http://example.com/a?b=1";
  private static final String SECOND = "https://www.taforever.com/a-rather-long/path/that-wraps";
  private static final String TEXT = "Read " + FIRST + ", then (" + SECOND + ").\nBye";

  private static List<String> urls(String text) {
    List<String> urls = new ArrayList<>();
    Matcher matcher = ClickableUrls.URL.matcher(text);
    while (matcher.find()) {
      urls.add(matcher.group());
    }
    return urls;
  }

  @Test
  public void findsUrlsWithoutSurroundingPunctuation() {
    assertEquals(List.of(FIRST, SECOND), urls(TEXT));
    assertEquals(List.of("HTTP://X.org/y/"), urls("see HTTP://X.org/y/!"));
    assertEquals(List.of(), urls("2v2 http:// www.example.com noobs only"));
  }

  @Test
  public void labelUrlsAreBlueAndCopied() throws Exception {
    Label label = new Label(TEXT);
    label.setWrapText(true);
    check(label);
  }

  @Test
  public void textAreaUrlsAreBlueAndCopied() throws Exception {
    TextArea textArea = new TextArea(TEXT);
    textArea.setWrapText(true);
    textArea.setEditable(false);
    textArea.getStyleClass().add("selectable-text");
    check(textArea);
  }

  @Test
  public void cutOffUrlIsCopiedWhole() {
    Label label = new Label(SECOND);
    show(label, 150, 20);
    runOnFxThreadAndWait(() -> {
      assertTrue("precondition: cut off", shownText(label).getText().length() < SECOND.length());
      click(label, 2);
      assertEquals(SECOND, Clipboard.getSystemClipboard().getString());
    });
  }

  @Test
  public void followsChangesOfTheText() {
    Label label = new Label("no link");
    show(label, 250, 30);
    assertFalse(hasBlue(label));
    runOnFxThreadAndWait(() -> label.setText(FIRST));
    assertTrue(hasBlue(label));
    runOnFxThreadAndWait(() -> label.setText(""));
    runOnFxThreadAndWait(() -> label.setText(FIRST));
    assertTrue(hasBlue(label));
    runOnFxThreadAndWait(() -> label.setText("no link"));
    assertFalse(hasBlue(label));
  }

  private void check(Control control) throws Exception {
    show(control, 250, 140);
    assertTrue(hasBlue(control));
    saveIfRequested(control);
    runOnFxThreadAndWait(() -> {
      click(control, TEXT.indexOf(FIRST) + 3);
      assertEquals(FIRST, Clipboard.getSystemClipboard().getString());
      click(control, TEXT.indexOf(SECOND) + SECOND.length() - 2);
      assertEquals(SECOND, Clipboard.getSystemClipboard().getString());
      click(control, TEXT.indexOf("Bye"));
      assertEquals("a click beside the links copies nothing", SECOND, Clipboard.getSystemClipboard().getString());
    });
  }

  private void show(Control control, double width, double height) {
    runOnFxThreadAndWait(() -> {
      if (control instanceof Label label) {
        ClickableUrls.install(label, mock(I18n.class));
      } else {
        ClickableUrls.install((TextArea) control, mock(I18n.class));
      }
      control.setMinSize(width, height);
      control.setMaxSize(width, height);
      getRoot().getStylesheets().setAll(getThemeFileUrl("theme/colors.css").toExternalForm(),
          getThemeFileUrl("theme/style.css").toExternalForm());
      getRoot().setStyle("-fx-background-color: #202020");
      getRoot().getChildren().setAll(new VBox(control));
    });
    settle();
  }

  private void settle() {
    for (int i = 0; i < 2; i++) {
      runOnFxThreadAndWait(() -> {
        getRoot().applyCss();
        getRoot().layout();
      });
    }
  }

  private static Text shownText(Control control) {
    return (Text) control.lookup(".text");
  }

  private static void click(Control control, int character) {
    Text text = shownText(control);
    Bounds bounds = new Path(text.rangeShape(character, character + 1)).getLayoutBounds();
    Point2D scene = text.localToScene(bounds.getCenterX(), bounds.getCenterY());
    Point2D screen = text.localToScreen(bounds.getCenterX(), bounds.getCenterY());
    Event.fireEvent(control, new MouseEvent(MouseEvent.MOUSE_CLICKED, scene.getX(), scene.getY(),
        screen.getX(), screen.getY(), MouseButton.PRIMARY, 1,
        false, false, false, false, true, false, false, false, false, true, null));
  }

  private WritableImage snapshot(Control control) {
    settle();
    WritableImage[] image = new WritableImage[1];
    runOnFxThreadAndWait(() -> image[0] = getRoot().snapshot(null, null));
    return image[0];
  }

  private boolean hasBlue(Control control) {
    WritableImage image = snapshot(control);
    for (int x = 0; x < image.getWidth(); x++) {
      for (int y = 0; y < image.getHeight(); y++) {
        Color color = image.getPixelReader().getColor(x, y);
        if (color.getBlue() > 0.6 && color.getBlue() - color.getRed() > 0.35) {
          return true;
        }
      }
    }
    return false;
  }

  /** For looking at the result: set the environment variable URL_SNAPSHOT_DIR. */
  private void saveIfRequested(Control control) throws Exception {
    String directory = System.getenv("URL_SNAPSHOT_DIR");
    if (directory != null) {
      ImageIO.write(SwingFXUtils.fromFXImage(snapshot(control), null), "png",
          new File(directory, control.getClass().getSimpleName() + ".png"));
    }
  }
}
