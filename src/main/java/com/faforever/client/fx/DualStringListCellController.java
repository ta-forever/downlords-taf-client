package com.faforever.client.fx;

import com.faforever.client.theme.UiService;
import com.google.common.base.Strings;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.util.Duration;
import javafx.scene.layout.HBox;
import javafx.scene.text.Font;
import javafx.scene.web.WebView;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
public class DualStringListCellController implements Controller<Node> {
  private final UiService uiService;
  public HBox root;
  public Label left;
  public Label right;
  private Tooltip tooltip;

  /**
   * One WebView shared by every cell's tooltip. Only one tooltip is visible at a time, so it is attached to the
   * tooltip being shown and detached again on hide. Previously every cell built its own WebView (a full native WebKit
   * page) eagerly, whether or not it was ever hovered. FX thread only.
   */
  private static WebView sharedToolTipWebView;

  public void setLeftText(String apply) {
    left.setText(apply);
  }

  public void setRightText(String apply) { right.setText(apply); }

  public void setWebViewToolTip(String html) {
    if (Strings.isNullOrEmpty(html)) {
      left.setTooltip(null);
      return;
    }
    if (tooltip == null) {
      tooltip = new Tooltip();
      tooltip.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
      tooltip.setShowDelay(Duration.seconds(.5));
      tooltip.setHideDelay(Duration.seconds(2));
      tooltip.setShowDuration(Duration.seconds(30));
      tooltip.setOnHidden(event -> tooltip.setGraphic(null));
    }
    // Re-arm for the current item: cells are reused by the ListView with different items.
    tooltip.setOnShowing(event -> {
      if (sharedToolTipWebView == null) {
        sharedToolTipWebView = new WebView();
        sharedToolTipWebView.setPrefSize(300, 250);
        uiService.registerWebView(sharedToolTipWebView);
      }
      sharedToolTipWebView.getEngine().loadContent(html);
      tooltip.setGraphic(sharedToolTipWebView);
    });
    left.setTooltip(tooltip);
  }

  public void applyFont(Font font) {
    left.setFont(font);
    right.setFont(font);
  }

  public void applyStyleClass(String styleClasses) {
    root.getStyleClass().addAll(styleClasses);
  }

  @Override
  public Node getRoot() {
    return root;
  }
}
