package com.faforever.client.game;

import com.faforever.client.i18n.I18n;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.ModService;
import com.faforever.client.notification.ImmediateNotification;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.patch.GameUpdater;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.test.AbstractPlainJavaFxTest;
import com.faforever.client.ui.preferences.event.GameDirectoryChooseEvent;
import com.faforever.client.update.ClientConfiguration;
import com.google.common.eventbus.EventBus;
import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class ModAnnouncementServiceTest extends AbstractPlainJavaFxTest {

  private final PreferencesService preferencesService = mock(PreferencesService.class);
  private final ModService modService = mock(ModService.class);
  private final GameService gameService = mock(GameService.class);
  private final GameUpdater gameUpdater = mock(GameUpdater.class);
  private final NotificationService notificationService = mock(NotificationService.class);
  private final EventBus eventBus = mock(EventBus.class);
  private final FeaturedMod featuredMod = new FeaturedMod();
  private ModAnnouncementService instance;

  @Before
  public void setUp() {
    instance = new ModAnnouncementService(preferencesService, modService, gameService, gameUpdater,
        notificationService, mock(I18n.class), eventBus);
    configure("{'announcements': [{'modTechnical': 'taesc', 'title': 'Escalation 10.4', 'text': 'Out\\nnow'}]}");
    featuredMod.setTechnicalName("taesc");
    when(modService.getFeaturedMod("taesc")).thenReturn(CompletableFuture.completedFuture(featuredMod));
    when(preferencesService.isGameExeValid("taesc")).thenReturn(true);
  }

  private void configure(String json) {
    when(preferencesService.getClientRemoteConfiguration()).thenReturn(new Gson().fromJson(json, ClientConfiguration.class));
  }

  private void requestUpdate() {
    ModAnnouncement announcement = instance.getAnnouncements().get(0);
    runOnFxThreadAndWait(() -> instance.requestUpdate(announcement));
  }

  /** Clicks the button with the given index in the one dialog shown so far. */
  private void answerConfirmation(int action) {
    ArgumentCaptor<ImmediateNotification> dialog = ArgumentCaptor.forClass(ImmediateNotification.class);
    verify(notificationService).addNotification(dialog.capture());
    runOnFxThreadAndWait(() -> dialog.getValue().getActions().get(action).call(null));
  }

  @Test
  public void readsAnnouncementsFromConfiguration() {
    ModAnnouncement announcement = instance.getAnnouncements().get(0);
    assertEquals("taesc", announcement.getFeaturedMod());
    assertEquals("Escalation 10.4", announcement.getTitle());
    assertEquals("Out\nnow", announcement.getText());
  }

  @Test
  public void skipsUnusableEntries() {
    configure("{'announcements': [null, {'title': ' '}, {'modTechnical': 'tacc'}, {'modTechnical': 'tacc', 'title': 'ok'}]}");
    List<ModAnnouncement> announcements = instance.getAnnouncements();
    assertEquals(1, announcements.size());
    assertEquals("ok", announcements.get(0).getTitle());

    configure("{}");
    assertTrue(instance.getAnnouncements().isEmpty());
    when(preferencesService.getClientRemoteConfiguration()).thenReturn(null);
    assertTrue(instance.getAnnouncements().isEmpty());
  }

  @Test
  public void dismissedAnnouncementStaysAwayUntilItsWordingChanges() {
    configure("{'announcements': [{'title': 'one'}, {'title': 'two'}]}");
    List<ModAnnouncement> listed = instance.getAnnouncements();
    ModAnnouncement two = listed.get(1);
    runOnFxThreadAndWait(() -> instance.dismiss(listed.get(0)));
    assertEquals("views see it go", List.of(two), listed);
    assertEquals("and it isn't read again", List.of(two), instance.getAnnouncements());
    assertEquals("two", listed.get(0).getTitle());

    configure("{'announcements': [{'title': 'one, updated'}, {'title': 'two'}]}");
    assertEquals(2, instance.getAnnouncements().size());
  }

  private boolean updateOffered(String entry) {
    configure("{'announcements': [" + entry + "]}");
    return instance.getAnnouncements().get(0).isUpdateOffered();
  }

  @Test
  public void updateButtonIsOptional() {
    assertTrue(updateOffered("{'title': 'x', 'modTechnical': 'taesc'}"));
    assertTrue(updateOffered("{'title': 'x', 'modTechnical': 'taesc', 'updateButton': true}"));
    assertFalse(updateOffered("{'title': 'x', 'modTechnical': 'taesc', 'updateButton': false}"));
    assertFalse("nothing to update", updateOffered("{'title': 'x', 'updateButton': true}"));
  }

  @Test
  public void updatesOnlyAfterConfirmation() {
    CompletableFuture<Boolean> update = new CompletableFuture<>();
    when(gameUpdater.forceUpdate(featuredMod)).thenReturn(update);

    requestUpdate();
    verifyNoInteractions(gameUpdater);

    answerConfirmation(0);
    verify(gameUpdater, timeout(5000)).forceUpdate(featuredMod);
    assertTrue(instance.updatingProperty().get());

    update.complete(true);
    verify(notificationService, timeout(5000)).addImmediateInfoNotification(any(), any(), any());
    runOnFxThreadAndWait(() -> { });
    assertFalse(instance.updatingProperty().get());
  }

  @Test
  public void cancelDoesNothing() {
    requestUpdate();
    answerConfirmation(1);
    verifyNoInteractions(gameUpdater);
    assertFalse(instance.updatingProperty().get());
  }

  @Test
  public void failureIsReportedAndButtonComesBack() {
    when(gameUpdater.forceUpdate(featuredMod)).thenThrow(new IllegalStateException("test"));
    requestUpdate();
    answerConfirmation(0);
    verify(notificationService, timeout(5000)).addImmediateErrorNotification(any(), any(), any());
    runOnFxThreadAndWait(() -> { });
    assertFalse(instance.updatingProperty().get());
  }

  @Test
  public void refusesWhileGameIsRunning() {
    when(gameService.isGameRunning()).thenReturn(true);
    requestUpdate();
    verify(notificationService).addImmediateWarnNotification("modAnnouncement.gameRunning");
    verify(notificationService, never()).addNotification(any(ImmediateNotification.class));
  }

  @Test
  public void opensInstallDialogForMissingMod() {
    when(preferencesService.isGameExeValid("taesc")).thenReturn(false);
    requestUpdate();
    verify(eventBus).post(any(GameDirectoryChooseEvent.class));
    verifyNoInteractions(gameUpdater, notificationService);
  }

  @Test
  public void reportsModThatDoesNotExist() {
    when(modService.getFeaturedMod("taesc")).thenReturn(CompletableFuture.failedFuture(new IllegalArgumentException("test")));
    requestUpdate();
    verify(notificationService).addImmediateErrorNotification(any(), any(), any());
    verifyNoInteractions(gameUpdater, eventBus);
  }
}
