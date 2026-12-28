package com.faforever.client.game;

import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.i18n.I18n;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.ModService;
import com.faforever.client.notification.Action;
import com.faforever.client.notification.ImmediateNotification;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.notification.Severity;
import com.faforever.client.patch.GameUpdater;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.ui.preferences.event.GameDirectoryChooseEvent;
import com.faforever.client.update.ClientConfiguration;
import com.google.common.eventbus.EventBus;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Announcements, mostly about featured mods, that dfc-config.json asks us to list among the custom games. */
@Lazy
@Service
@Slf4j
@RequiredArgsConstructor
public class ModAnnouncementService {

  private final PreferencesService preferencesService;
  private final ModService modService;
  private final GameService gameService;
  private final GameUpdater gameUpdater;
  private final NotificationService notificationService;
  private final I18n i18n;
  private final EventBus eventBus;

  /** Only touched on the JavaFX thread. */
  private final ReadOnlyBooleanWrapper updating = new ReadOnlyBooleanWrapper(false);

  /** What is listed at the moment, for all views. */
  private final ObservableList<ModAnnouncement> announcements = FXCollections.observableArrayList();
  private final ObservableList<ModAnnouncement> readOnlyAnnouncements = FXCollections.unmodifiableObservableList(announcements);
  /** Not saved: after a restart the user sees them again. */
  private final Set<ClientConfiguration.Announcement> dismissed = new HashSet<>();

  /**
   * Announcements in the current configuration, without those the user has dismissed. The list is always the same one
   * and loses an announcement when it is dismissed.
   */
  public ObservableList<ModAnnouncement> getAnnouncements() {
    List<ModAnnouncement> current = readAnnouncements();
    if (!configurations(current).equals(configurations(announcements))) {
      announcements.setAll(current);
    }
    return readOnlyAnnouncements;
  }

  private static List<ClientConfiguration.Announcement> configurations(List<ModAnnouncement> announcements) {
    return announcements.stream().map(ModAnnouncement::getConfiguration).toList();
  }

  /** Hides the announcement until the client is restarted, or its wording changes. */
  public void dismiss(ModAnnouncement announcement) {
    JavaFxUtil.assertApplicationThread();
    dismissed.add(announcement.getConfiguration());
    announcements.removeIf(listed -> listed.getConfiguration().equals(announcement.getConfiguration()));
  }

  private List<ModAnnouncement> readAnnouncements() {
    ClientConfiguration configuration = preferencesService.getClientRemoteConfiguration();
    if (configuration == null || configuration.getAnnouncements() == null) {
      return List.of();
    }
    List<ModAnnouncement> usable = new ArrayList<>();
    for (ClientConfiguration.Announcement entry : configuration.getAnnouncements()) {
      // a trailing comma in the JSON array yields a null entry
      if (entry == null || StringUtils.isBlank(entry.getTitle())) {
        log.warn("Ignoring mod announcement without title: {}", entry);
        continue;
      }
      usable.add(new ModAnnouncement(-1 - usable.size(), entry));
    }
    usable.removeIf(announcement -> dismissed.contains(announcement.getConfiguration()));
    return usable;
  }

  /** Whether an update started from an announcement is under way. */
  public ReadOnlyBooleanProperty updatingProperty() {
    return updating.getReadOnlyProperty();
  }

  /**
   * After confirmation, updates the announcement's mod through git whatever its auto-update preference is.
   * A mod that isn't installed yet gets the usual install dialog instead.
   */
  public void requestUpdate(ModAnnouncement announcement) {
    JavaFxUtil.assertApplicationThread();
    String modTechnical = announcement.getFeaturedMod();
    if (refuseWhileGameRunning()) {
      return;
    }

    // looked up before anything else, because the install dialog silently ignores a mod that doesn't exist
    modService.getFeaturedMod(modTechnical)
        .thenAccept(featuredMod -> {
          if (preferencesService.isGameExeValid(modTechnical)) {
            confirmUpdate(featuredMod);
          } else {
            eventBus.post(new GameDirectoryChooseEvent(modTechnical));
          }
        })
        .exceptionally(throwable -> {
          log.warn("Mod {} of an announcement could not be looked up", modTechnical, throwable);
          notificationService.addImmediateErrorNotification(throwable, "modAnnouncement.failed", modTechnical);
          return null;
        });
  }

  private void confirmUpdate(FeaturedMod featuredMod) {
    notificationService.addNotification(new ImmediateNotification(
        i18n.get("modAnnouncement.confirm.title", featuredMod.getDisplayName()),
        i18n.get("modAnnouncement.confirm.text", featuredMod.getDisplayName()),
        Severity.INFO,
        List.of(
            new Action(i18n.get("modAnnouncement.update"), event -> update(featuredMod)),
            new Action(i18n.get("cancel")))));
  }

  private void update(FeaturedMod featuredMod) {
    // a game may have started, or another update been confirmed, while the dialog was open
    if (updating.get() || refuseWhileGameRunning()) {
      return;
    }
    updating.set(true);
    log.info("Updating {} at the user's request", featuredMod.getTechnicalName());
    // the updater inspects the mod's files before it starts its background task, so keep it off the JavaFX thread
    CompletableFuture.supplyAsync(() -> gameUpdater.forceUpdate(featuredMod))
        .thenCompose(future -> future)
        .whenComplete((updated, throwable) -> {
          JavaFxUtil.runLater(() -> updating.set(false));
          if (throwable != null) {
            log.warn("Update of {} failed", featuredMod.getTechnicalName(), throwable);
            notificationService.addImmediateErrorNotification(throwable, "modAnnouncement.failed", featuredMod.getDisplayName());
          } else if (updated) {
            notificationService.addImmediateInfoNotification("modAnnouncement.done.title", "modAnnouncement.done.text", featuredMod.getDisplayName());
          }
        });
  }

  /** The game holds its files open, so they can't be replaced. */
  private boolean refuseWhileGameRunning() {
    if (!gameService.isGameRunning()) {
      return false;
    }
    notificationService.addImmediateWarnNotification("modAnnouncement.gameRunning");
    return true;
  }
}
