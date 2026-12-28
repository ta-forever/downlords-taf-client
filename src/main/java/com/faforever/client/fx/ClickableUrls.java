package com.faforever.client.fx;

import com.faforever.client.i18n.I18n;
import com.faforever.client.util.ClipboardUtil;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.Path;
import javafx.scene.text.Text;
import javafx.stage.PopupWindow.AnchorLocation;

import java.util.Objects;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shows URLs within the text of a label or text area in blue, and lets the user copy one by clicking it.
 * Only for text that we publish ourselves, such as announcements. Not for text by players, such as game titles: they
 * could link to anything, and this would invite others to follow.
 */
public final class ClickableUrls {

  /** Punctuation at the end belongs to the sentence around the URL. */
  static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]*[^\\s<>\"'.,;:!?()\\[\\]]", Pattern.CASE_INSENSITIVE);

  private final Control control;
  private final Supplier<String> fullText;
  private final I18n i18n;
  private final Tooltip tooltip = new Tooltip();
  private String hoveredUrl;

  private ClickableUrls(Control control, Supplier<String> fullText, I18n i18n) {
    this.control = control;
    this.fullText = fullText;
    this.i18n = i18n;
    tooltip.setAnchorLocation(AnchorLocation.CONTENT_BOTTOM_LEFT);
    // filters, because a text area's own handlers may consume the events
    control.addEventFilter(MouseEvent.MOUSE_MOVED, event -> onHover(urlAt(event), event));
    control.addEventFilter(MouseEvent.MOUSE_EXITED, event -> onHover(null, event));
    control.addEventFilter(MouseEvent.MOUSE_CLICKED, this::onClicked);
    // eg an announcement was dismissed while the mouse was over its card
    control.sceneProperty().addListener(observable -> tooltip.hide());
  }

  public static void install(Label label, I18n i18n) {
    label.setSkin(new UrlHighlights.HighlightingLabelSkin(label));
    new ClickableUrls(label, label::getText, i18n);
  }

  public static void install(TextArea textArea, I18n i18n) {
    textArea.setSkin(new UrlHighlights.HighlightingTextAreaSkin(textArea));
    new ClickableUrls(textArea, textArea::getText, i18n);
  }

  private void onHover(String url, MouseEvent event) {
    if (Objects.equals(url, hoveredUrl)) {
      return;
    }
    hoveredUrl = url;
    // a text area's content has a cursor of its own
    Node content = control.lookup(".content");
    (content == null ? control : content).setCursor(url == null ? null : Cursor.HAND);
    if (url == null) {
      tooltip.hide();
    } else {
      showTooltip(i18n.get("tada.toClipboard"), event);
    }
  }

  private void onClicked(MouseEvent event) {
    // the end of a drag, which selects text, is not a click
    if (event.getButton() != MouseButton.PRIMARY || !event.isStillSincePress()) {
      return;
    }
    String url = urlAt(event);
    if (url != null) {
      ClipboardUtil.copyToClipboard(url);
      showTooltip(i18n.get("clipboard.linkCopied"), event);
    }
  }

  private void showTooltip(String text, MouseEvent event) {
    tooltip.setText(text);
    // above the mouse: below it is where a game card's own tooltip goes
    tooltip.show(control, event.getScreenX(), event.getScreenY() - 10);
  }

  private String urlAt(MouseEvent event) {
    String full = fullText.get();
    if (full == null || !(control.lookup(".text") instanceof Text shown)) {
      return null;
    }
    // A label that is too small shows only the beginning of its text and an ellipsis; what is copied is the whole URL
    int shownLength = shown.getText().length();
    Point2D point = shown.sceneToLocal(event.getSceneX(), event.getSceneY());
    Matcher matcher = URL.matcher(full);
    while (matcher.find() && matcher.start() < shownLength) {
      Path area = new Path(shown.rangeShape(matcher.start(), Math.min(matcher.end(), shownLength)));
      area.setFill(Color.BLACK);
      if (area.contains(point)) {
        return matcher.group();
      }
    }
    return null;
  }
}
