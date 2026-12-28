package com.faforever.client.fx;

import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.DoubleBinding;
import javafx.beans.property.DoubleProperty;
import javafx.beans.value.ObservableStringValue;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.skin.LabelSkin;
import javafx.scene.control.skin.TextAreaSkin;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.Matcher;

/**
 * Shows the URLs within the text of a label or text area in blue. Neither control can colour a part of its text, so
 * a copy of the text, of which only the URL is visible, is laid exactly over the original for each URL.
 */
final class UrlHighlights {

  static final Color COLOR = Color.web("#5cb3ff");

  private final Control control;
  private final ObservableStringValue fullText;
  private final ObservableList<Node> children;
  private final List<Text> overlays = new ArrayList<>();

  private UrlHighlights(Control control, ObservableStringValue fullText, ObservableList<Node> children) {
    this.control = control;
    this.fullText = fullText;
    this.children = children;
    fullText.addListener(observable -> update());
    update();
  }

  private void update() {
    children.removeAll(overlays);
    overlays.clear();
    String full = fullText.get();
    if (full != null && control.lookup(".text") instanceof Text shown) {
      Matcher matcher = ClickableUrls.URL.matcher(full);
      while (matcher.find()) {
        overlays.add(createOverlay(shown, matcher.start(), matcher.end()));
      }
    }
    children.addAll(overlays);
  }

  private Text createOverlay(Text shown, int start, int end) {
    Text overlay = new Text();
    overlay.setManaged(false);
    overlay.setMouseTransparent(true);
    overlay.textProperty().bind(shown.textProperty());
    overlay.fontProperty().bind(shown.fontProperty());
    overlay.wrappingWidthProperty().bind(shown.wrappingWidthProperty());
    overlay.textAlignmentProperty().bind(shown.textAlignmentProperty());
    overlay.lineSpacingProperty().bind(shown.lineSpacingProperty());
    overlay.textOriginProperty().bind(shown.textOriginProperty());
    overlay.boundsTypeProperty().bind(shown.boundsTypeProperty());
    overlay.fontSmoothingTypeProperty().bind(shown.fontSmoothingTypeProperty());
    overlay.layoutXProperty().bind(offsetInControl(shown, Node::layoutXProperty));
    overlay.layoutYProperty().bind(offsetInControl(shown, Node::layoutYProperty));

    overlay.setFill(Color.TRANSPARENT);
    overlay.setSelectionFill(COLOR);
    select(overlay, start, end);
    // Text drops its selection whenever its text changes, so this can't be a binding
    overlay.textProperty().addListener((observable, oldValue, newValue) -> select(overlay, start, end));
    return overlay;
  }

  /** A label that is too small shows only the beginning of its text. */
  private static void select(Text overlay, int start, int end) {
    int length = overlay.getText().length();
    boolean visible = start < length;
    overlay.setSelectionStart(visible ? start : -1);
    overlay.setSelectionEnd(visible ? Math.min(end, length) : -1);
  }

  /** The text of a text area is nested several levels deep. */
  private DoubleBinding offsetInControl(Text shown, Function<Node, DoubleProperty> layoutOffset) {
    List<DoubleProperty> offsets = new ArrayList<>();
    for (Node node = shown; node != null && node != control; node = node.getParent()) {
      offsets.add(layoutOffset.apply(node));
    }
    return Bindings.createDoubleBinding(() -> offsets.stream().mapToDouble(DoubleProperty::get).sum(),
        offsets.toArray(Observable[]::new));
  }

  static final class HighlightingLabelSkin extends LabelSkin {

    private final UrlHighlights highlights;

    HighlightingLabelSkin(Label label) {
      super(label);
      highlights = new UrlHighlights(label, label.textProperty(), getChildren());
    }

    /** Replaces all children, and is also called by the super constructor. */
    @Override
    protected void updateChildren() {
      super.updateChildren();
      if (highlights != null) {
        highlights.update();
      }
    }
  }

  static final class HighlightingTextAreaSkin extends TextAreaSkin {

    private final UrlHighlights highlights;

    HighlightingTextAreaSkin(TextArea textArea) {
      super(textArea);
      highlights = new UrlHighlights(textArea, textArea.textProperty(), getChildren());
      // the text can only be found once the scroll pane around it has its skin
      ((ScrollPane) textArea.lookup(".scroll-pane")).skinProperty().addListener(observable -> highlights.update());
    }
  }
}
