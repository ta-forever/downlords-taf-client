package com.faforever.client.play;

import com.faforever.client.chat.ChatController;
import com.faforever.client.chat.ChatMessage;
import com.faforever.client.chat.ChatService;
import com.faforever.client.chat.MatchmakingChatController;
import com.faforever.client.chat.event.ChatMessageEvent;
import com.faforever.client.fx.AbstractViewController;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.game.CustomGamesController;
import com.faforever.client.game.Game;
import com.faforever.client.game.GameDetailController;
import com.faforever.client.game.GameService;
import com.faforever.client.game.ModAnnouncement;
import com.faforever.client.game.ModAnnouncementController;
import com.faforever.client.game.ModAnnouncementService;
import com.faforever.client.i18n.I18n;
import com.faforever.client.main.event.NavigateEvent;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.theme.UiService;
import com.google.common.eventbus.EventBus;
import org.springframework.beans.factory.DisposableBean;
import com.google.common.eventbus.Subscribe;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.WeakListChangeListener;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TabPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class PlayController extends AbstractViewController<Node> implements DisposableBean {

  private final GameService gameService;
  private final UiService uiService;
  private final EventBus eventBus;
  private final PreferencesService preferencesService;
  private final ChatService chatService;
  private final I18n i18n;
  private final ModAnnouncementService modAnnouncementService;

  public StackPane playRoot;
  public Node customGames;
  public Node mainChat;
  public TabPane gameChat;
  public SplitPane chatContainer;
  public SplitPane mainViewContainer;
  public Pane customGamesContainer;
  public HBox mainChatContainer;
  public HBox gameChatContainer;
  public VBox userListContainer;
  public ScrollPane gameDetailContainer;
  public VBox gameDetailWrapper;
  public Node mainChatUserListContainer;

  private CustomGamesController customGamesController;
  private ChatController mainChatController;
  private MatchmakingChatController gameChatController;
  private GameDetailController gameDetailController;
  private ModAnnouncementController modAnnouncementController;
  /** The announcement in the detail pane, null if a game or nothing is there. */
  private ModAnnouncement focusedAnnouncement;
  /** Has to be kept here, because the list only refers to it weakly. */
  private final ListChangeListener<ModAnnouncement> announcementsListener = change -> onAnnouncementsChanged();
  private GamePopoutController gamePopoutController;

  public PlayController(GameService gameService, UiService uiService, EventBus eventBus,
                        PreferencesService preferencesService, ChatService chatService, I18n i18n,
                        ModAnnouncementService modAnnouncementService) {
    this.gameService = gameService;
    this.uiService = uiService;
    this.eventBus = eventBus;
    this.preferencesService = preferencesService;
    this.chatService = chatService;
    this.i18n = i18n;
    this.modAnnouncementService = modAnnouncementService;

    eventBus.register(this);
  }

  @Override
  public void initialize() {
    gamePopoutController = uiService.loadFxml("theme/play/game_popout.fxml");
    this.dockChatController(uiService.loadFxml("theme/play/teammatchmaking/matchmaking_chat.fxml"));
    gameDetailController = uiService.loadFxml("theme/play/game_detail.fxml");

    gameDetailContainer.setContent(gameDetailController.getRoot());
    JavaFxUtil.bindManagedToVisible(gameDetailContainer);
    gameDetailContainer.setVisible(false);
    // Wrapper follows the ScrollPane: when no game is selected, the
    // ScrollPane goes invisible+unmanaged via setFocusedGame, and we
    // want the whole 250px-pinned column to collapse with it instead
    // of leaving an empty void on the right at first load.
    gameDetailWrapper.visibleProperty().bind(gameDetailContainer.visibleProperty());
    JavaFxUtil.bindManagedToVisible(gameDetailWrapper);
    JavaFxUtil.bindManagedToVisible(gameChatContainer);

    gameService.getCurrentGameProperty().addListener((obs, oldValue, newValue) -> {
      setCurrentGame(newValue);
      if (newValue != null) {
        setFocusedGame(newValue);
      }
    });
    gameService.getAutoJoinRequestedGameProperty().addListener((obs, oldValue, newValue) -> {
      if (newValue != null) {
        setFocusedGame(newValue);
      }
    });
    setCurrentGame(gameService.getCurrentGame());
    setFocusedGame(gameService.getCurrentGame());

    customGamesController = CustomGamesController.getController(customGames);
    customGamesController.setOnSelectedListener(game -> setFocusedGame(game));
    customGamesController.setCreateGameDialogRoot(playRoot);
    modAnnouncementService.getAnnouncements().addListener(new WeakListChangeListener<>(announcementsListener));

    mainChatController = ChatController.getController(mainChat);
    mainChatController.setUserListContainer(userListContainer);

    mainViewContainer.widthProperty().addListener((obs, oldValue, newValue) -> setChatContainerOrientation());
    mainViewContainer.heightProperty().addListener((obs, oldValue, newValue) -> setChatContainerOrientation());
    setChatContainerOrientation();
  }

  public MatchmakingChatController undockChatController() {
    if (gameChatController != null) {
      gameChat.getTabs().remove(gameChatController.getRoot());
    }
    return gameChatController;
  }

  public void dockChatController(MatchmakingChatController chatController) {
    if (chatController != null) {
      this.gameChatController = chatController;
      gameChat.getTabs().add(chatController.getRoot());
    }
  }

  @Override
  protected void onDisplay(NavigateEvent navigateEvent) {
    customGamesController.display(navigateEvent);
    mainChatController.display(navigateEvent);
    gameChatController.display(navigateEvent);
  }

  @Override
  public void onHide() {
  }

  @Override
  public void destroy() {
    gameDetailController.sever();
  }

  @Override
  public Node getRoot() {
    return playRoot;
  }

  @Subscribe
  public void onChatMessage(ChatMessageEvent event) {
    ChatMessage message = event.getMessage();
    if (message.getSource().equals(gameChatController.getReceiver())) {
      JavaFxUtil.runLater(() -> gameChatController.onChatMessage(message));
    }
  }

  private void setCurrentGame(Game game) {
    if (preferencesService.getPreferences().getGameRoomPopout()) {
      enableGameRoomPopout(game != null);
      enableGameChatBox(false);
      setGameChatBoxChannel(game);
    }
    else {
      enableGameRoomPopout(false);
      enableGameChatBox(game != null);
      setGameChatBoxChannel(game);
      setChatContainerOrientation();
    }
  }

  /** Puts a game into the detail pane if the announcement there has been dismissed. */
  private void onAnnouncementsChanged() {
    // later, when the table and the tiles have dealt with the change
    Platform.runLater(() -> {
      if (focusedAnnouncement != null && !modAnnouncementService.getAnnouncements().contains(focusedAnnouncement)) {
        setFocusedGame(null);
        customGamesController.selectDefaultGame();
      }
    });
  }

  private void setFocusedGame(Game game) {
    focusedAnnouncement = game instanceof ModAnnouncement focused ? focused : null;
    gameDetailContainer.setVisible(game != null);
    if (game instanceof ModAnnouncement announcement) {
      if (modAnnouncementController == null) {
        modAnnouncementController = uiService.loadFxml("theme/play/mod_announcement_detail.fxml");
      }
      modAnnouncementController.setAnnouncement(announcement);
      gameDetailContainer.setContent(modAnnouncementController.getRoot());
      return;
    }
    gameDetailContainer.setContent(gameDetailController.getRoot());
    gameDetailController.setGame(game);
  }

  private void setGameChatBoxChannel(Game game) {
    if (game != null) {
      gameChatController.setChannel(gameService.getInGameIrcChannel(game));
      // Label the game chat box "<host>'s Game" rather than the raw channel name — stable and never
      // revealing a server badword rewrite of the title.
      gameChatController.setDisplayTitle(i18n.get("game.chatChannel.title", game.getHost()));
      gameChatController.setTopic(String.format("%s's Game: %s", game.getHost(), game.getTitle()));
    }
    else {
      gameChatController.close();
    }
  }

  private void setChatContainerOrientation() {
    if (!gameChatContainer.isVisible()) {
      return;
    }

    double width = mainViewContainer.getWidth();
    double height = mainViewContainer.getHeight();

    if (width < height && !mainViewContainer.getItems().contains(gameChatContainer)) {
      chatContainer.getItems().remove(gameChatContainer);
      mainViewContainer.getItems().add(gameChatContainer);
      mainViewContainer.setDividerPositions(0.333, 0.667);
    }
    else if (width > height && !chatContainer.getItems().contains(gameChatContainer)) {
      mainViewContainer.getItems().remove(gameChatContainer);
      chatContainer.getItems().add(gameChatContainer);
      mainViewContainer.setDividerPositions(0.5);
      chatContainer.setDividerPositions(0.499); // 0.5 doesn't work ... ??
    }
  }

  private void enableGameChatBox(boolean enable) {
    double mainViewContainerWidth = mainViewContainer.getWidth();

    if (mainViewContainerWidth > 0.0 && enable && !chatService.isChatBannedAllChannels()) {
      gameChatContainer.setVisible(true);
    }
    else {
      gameChatContainer.setVisible(false);
      chatContainer.getItems().remove(gameChatContainer);
      mainViewContainer.getItems().remove(gameChatContainer);
    }
  }

  private void enableGameRoomPopout(boolean enable) {
    if (enable) {
      gamePopoutController.show();
      gamePopoutController.getStage().setOnCloseRequest((event) -> this.setGameRoomPopoutOption(false));
      gameChatController.getDockButton().setOnAction((event) -> this.setGameRoomPopoutOption(false));
      gameChatController.getDockButton().getTooltip().setText(i18n.get("game.chatBox.dock"));
      gamePopoutController.dockChatController(this.undockChatController());

    } else {
      if (gamePopoutController.fxStage != null) {
        gamePopoutController.fxStage.getStage().close();
      }
      gameChatController.getDockButton().setOnAction((event) -> this.setGameRoomPopoutOption(true));
      gameChatController.getDockButton().getTooltip().setText(i18n.get("game.chatBox.undock"));
      this.dockChatController(gamePopoutController.undockChatController());
    }
  }

  private void setGameRoomPopoutOption(boolean option) {
    preferencesService.getPreferences().setGameRoomPopout(option);
    preferencesService.storeInBackground();
    this.setCurrentGame(gameService.getCurrentGame());
  }
}
