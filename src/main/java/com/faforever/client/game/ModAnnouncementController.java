package com.faforever.client.game;

import com.faforever.client.fx.ClickableUrls;
import com.faforever.client.fx.Controller;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.i18n.I18n;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.ModService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.Pane;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/** A {@link ModAnnouncement}, either as a card among the game tiles or in the game detail pane. */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
public class ModAnnouncementController implements Controller<Node> {

  private final ModAnnouncementService modAnnouncementService;
  private final ModService modService;
  private final PreferencesService preferencesService;
  private final I18n i18n;

  public Pane announcementRoot;
  public Label titleLabel;
  public Label modLabel;
  /** Only on the card: the text, cut off if it is long. */
  public Label textLabel;
  /** Only in the detail pane: the whole text, from which any part, eg a URL, can be selected and copied. */
  public TextArea textArea;
  public Button updateButton;
  public Button dismissButton;

  private ModAnnouncement announcement;
  private Consumer<Game> onSelectedListener;
  /** Kept here because the preferences, which outlive this view, only refer to it weakly. */
  private InvalidationListener installationListener;

  @Override
  public void initialize() {
    updateButton.disableProperty().bind(modAnnouncementService.updatingProperty());
    JavaFxUtil.bindManagedToVisible(updateButton, modLabel);
    ClickableUrls.install(titleLabel, i18n);
    if (textLabel != null) {
      ClickableUrls.install(textLabel, i18n);
    }
    if (textArea != null) {
      ClickableUrls.install(textArea, i18n);
      fitHeightToText(textArea);
    }
  }

  /** A text area has a fixed number of rows by default; this one is to be as tall as its text, like a label. */
  private static void fitHeightToText(TextArea textArea) {
    // Only the skin's own text node has the exact height, and it can be looked up once the scroll pane around it has
    // a skin too. ClickableUrls has already given the text area its own.
    ((ScrollPane) textArea.lookup(".scroll-pane")).skinProperty().addListener(observable -> Platform.runLater(() -> {
      Node text = textArea.lookup(".text");
      if (text != null) {
        textArea.prefHeightProperty().bind(Bindings.createDoubleBinding(
            () -> Math.ceil(text.getLayoutBounds().getHeight()) + 2, text.layoutBoundsProperty()));
      }
    }));
  }

  public void setAnnouncement(ModAnnouncement announcement) {
    this.announcement = announcement;
    installationListener = null;
    updateButton.setText(i18n.get("modAnnouncement.update"));
    titleLabel.setText(announcement.getTitle());
    if (textLabel != null) {
      textLabel.setText(announcement.getText());
    }
    if (textArea != null) {
      textArea.setText(announcement.getText());
    }
    updateButton.setVisible(announcement.isUpdateOffered());
    modLabel.setVisible(announcement.hasMod());
    if (!announcement.hasMod()) {
      return;
    }
    modLabel.setText(announcement.getFeaturedMod());
    modService.getFeaturedMod(announcement.getFeaturedMod())
        .thenAccept(featuredMod -> JavaFxUtil.runLater(() -> {
          // the detail pane may have moved on to another announcement
          if (this.announcement == announcement) {
            modLabel.setText(featuredMod.getDisplayName());
            labelButtonByInstallation(featuredMod);
          }
        }));
  }

  /** The button offers to install a mod that the user doesn't have, until they have installed it. */
  private void labelButtonByInstallation(FeaturedMod featuredMod) {
    ModAnnouncement shown = announcement;
    Runnable updateText = () -> {
      if (announcement == shown) {
        updateButton.setText(preferencesService.isGameExeValid(featuredMod.getTechnicalName())
            ? i18n.get("modAnnouncement.update")
            : i18n.get("game.create.download", featuredMod.getDisplayName()));
      }
    };
    updateText.run();
    installationListener = observable -> JavaFxUtil.runLater(updateText);
    WeakInvalidationListener weakListener = new WeakInvalidationListener(installationListener);
    TotalAnnihilationPrefs taPrefs = preferencesService.getTotalAnnihilation(featuredMod.getTechnicalName());
    taPrefs.getInstalledExePathProperty().addListener(weakListener);
    taPrefs.getEngineProperty().addListener(weakListener);
  }

  public void setOnSelectedListener(Consumer<Game> onSelectedListener) {
    this.onSelectedListener = onSelectedListener;
  }

  public void onMousePressed() {
    if (onSelectedListener != null) {
      onSelectedListener.accept(announcement);
    }
  }

  public void onDismissButtonClicked() {
    modAnnouncementService.dismiss(announcement);
  }

  public void onUpdateButtonClicked() {
    modAnnouncementService.requestUpdate(announcement);
  }

  @Override
  public Node getRoot() {
    return announcementRoot;
  }
}
