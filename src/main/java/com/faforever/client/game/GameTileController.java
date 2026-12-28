package com.faforever.client.game;

import com.faforever.client.chat.ChatService;
import com.faforever.client.fa.relay.event.AutoJoinRequestEvent;
import com.faforever.client.fx.DefaultImageView;
import com.faforever.client.fx.ClickableUrls;
import com.faforever.client.fx.Controller;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.i18n.I18n;
import com.faforever.client.leaderboard.Leaderboard;
import com.faforever.client.library.LibraryPrompts;
import com.faforever.client.leaderboard.LeaderboardService;
import com.faforever.client.library.LibraryGameInfo;
import com.faforever.client.library.LibraryMapPreviewService;
import com.faforever.client.map.MapService;
import com.faforever.client.map.MapService.PreviewType;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.ModService;
import com.faforever.client.player.Player;
import com.faforever.client.player.PlayerService;
import com.faforever.client.player.event.CurrentPlayerInfo;
import com.faforever.client.remote.domain.GameStatus;
import com.faforever.client.replay.BrowserWatchService;
import com.faforever.client.theme.UiService;
import com.faforever.client.vault.replay.WatchButtonController;
import com.google.common.base.Joiner;
import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.collections.ObservableMap;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.ObjectBinding;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static com.faforever.client.leaderboard.LeaderboardService.DEFAULT_RATING_TYPE;
import static javafx.beans.binding.Bindings.createObjectBinding;
import static javafx.beans.binding.Bindings.createStringBinding;

@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Component
@RequiredArgsConstructor
@Slf4j
public class GameTileController implements Controller<Node> {

  private final MapService mapService;
  private final LibraryMapPreviewService libraryMapPreviewService;
  private final I18n i18n;
  private final JoinGameHelper joinGameHelper;
  private final ModService modService;
  private final GameService gameService;
  private final PlayerService playerService;
  private final ChatService chatService;
  private final EventBus eventBus;
  private final UiService uiService;
  private final LeaderboardService leaderboardService;
  private final BrowserWatchService browserWatchService;
  private final LibraryPrompts libraryPrompts;
  private final InvalidationListener libraryListener = observable -> JavaFxUtil.runLater(this::updateLibraryState);
  private String modDisplayName;
  public Node lockIconLabel;
  public Label gameTypeLabel;
  public Node gameCardRoot;
  public Label gameMapLabel;
  public Label gameTitleLabel;
  public Label gameStatusLabel;
  public Label numberOfPlayersLabel;
  public Label ratingLabel;
  public Label hostLabel;
  public Label modsLabel;
  public Label liveReplayDelayLabel;
  public DefaultImageView mapImageView;
  public Label gameRatingTypeLabel;
  public Label gameRatingTypeGlobalLabel;
  private Consumer<Game> onSelectedListener;
  private Game game;
  private Timeline gameTimeSinceStartUpdater;
  public Label gameTimeSinceStartLabel;

  public Button joinButton;
  public Button autoJoinButton;
  public Button leaveButton;
  public Button startButton;
  public Node watchButton;

  public WatchButtonController watchButtonController;
  private InvalidationListener thisGameStatusInvalidationListener;
  private WeakInvalidationListener weakThisGameStatusListener;

  private ChangeListener<GameStatus> currentGameStatusListener;
  private ChangeListener<Number> gameRunningListener;
  private ChangeListener<Game> autoJoinRequestedGameListener;

  public void setOnSelectedListener(Consumer<Game> onSelectedListener) {
    this.onSelectedListener = onSelectedListener;
  }

  /* sever ties to external objects so that this instance can be garbage collected */
  public void sever() {
    if (gameTimeSinceStartUpdater !=null) {
      gameTimeSinceStartUpdater.stop();
    }
    eventBus.unregister(this);
  }

  public void initialize() {
    watchButton = watchButtonController.getRoot();
    ClickableUrls.install(gameTitleLabel, i18n);
    mapImageView.setDefaultImage(uiService.getThemeImage(UiService.UNKNOWN_MAP_IMAGE));

    modsLabel.managedProperty().bind(modsLabel.visibleProperty());
    modsLabel.visibleProperty().bind(modsLabel.textProperty().isNotEmpty());
    gameTypeLabel.managedProperty().bind(gameTypeLabel.visibleProperty());
    gameRatingTypeLabel.managedProperty().bind(gameRatingTypeLabel.visibleProperty());
    ratingLabel.visibleProperty().bind(gameRatingTypeLabel.visibleProperty());
    lockIconLabel.managedProperty().bind(lockIconLabel.visibleProperty());

    // make a bit more room for the autoJoin button's text
    leaveButton.managedProperty().bind(autoJoinButton.visibleProperty().not());
    startButton.managedProperty().bind(autoJoinButton.visibleProperty().not());
    joinButton.managedProperty().bind(autoJoinButton.visibleProperty().not());
    autoJoinButton.managedProperty().bind(autoJoinButton.visibleProperty());
    // Not tied to autoJoin's visibility any more: the two used to appear under identical
    // conditions, but watching now survives into a staging room (browser only) while autojoin
    // does not, and a visible-but-unmanaged button is never laid out.
    watchButton.managedProperty().bind(watchButton.visibleProperty());

    // getStyle.contains doesn't work.  so we'll use this user data to track whether "activated" style has been applied
    autoJoinButton.setUserData(Boolean.FALSE);

    thisGameStatusInvalidationListener = observable -> onGameStatusChanged();
    weakThisGameStatusListener = new WeakInvalidationListener(thisGameStatusInvalidationListener);

    currentGameStatusListener = (obs, newValue, oldValue) -> JavaFxUtil.runLater(() -> updateButtonsVisibility(
        gameService.getCurrentGame(), gameService.getAutoJoinRequestedGameProperty().get(),
        playerService.getCurrentPlayer().get()));
    gameRunningListener = (obs, newValue, oldValue) -> JavaFxUtil.runLater(() -> updateButtonsVisibility(
        gameService.getCurrentGame(), gameService.getAutoJoinRequestedGameProperty().get(),
        playerService.getCurrentPlayer().get()));
    autoJoinRequestedGameListener = (obs, newValue, oldValue) -> JavaFxUtil.runLater(() -> updateButtonsVisibility(
        gameService.getCurrentGame(), gameService.getAutoJoinRequestedGameProperty().get(),
        playerService.getCurrentPlayer().get()));

    JavaFxUtil.addListener(gameService.getCurrentGameStatusProperty(), new WeakChangeListener<>(currentGameStatusListener));
    JavaFxUtil.addListener(gameService.runningGameUidProperty(), new WeakChangeListener<>(gameRunningListener));
    JavaFxUtil.addListener(gameService.getAutoJoinRequestedGameProperty(), new WeakChangeListener<>(autoJoinRequestedGameListener));

    gameTimeSinceStartLabel.setVisible(false);
    gameTimeSinceStartUpdater = new Timeline(1,new KeyFrame(javafx.util.Duration.seconds(0), (ActionEvent event) -> {
      if (this.game == null) {
        gameTimeSinceStartUpdater.stop();
        gameTimeSinceStartLabel.setVisible(false);
        return;
      }
      if (this.game.getStartTime() != null) {
        Duration timeSinceStart = Duration.between(this.game.getStartTime(), Instant.now());
        gameTimeSinceStartLabel.setText(String.format("%d:%s", timeSinceStart.toMinutes(), StringUtils.leftPad(String.valueOf(timeSinceStart.toSecondsPart()),2,"0")));
        gameTimeSinceStartLabel.setVisible(!timeSinceStart.isNegative());
      }
      else {
        gameTimeSinceStartLabel.setVisible(false);
      }
      if (this.game.getStatus().equals(GameStatus.ENDED)) {
        gameTimeSinceStartUpdater.stop();
      }
    }), new KeyFrame(javafx.util.Duration.seconds(1)));
    gameTimeSinceStartUpdater.setCycleCount(Timeline.INDEFINITE);

    eventBus.register(this);
  }

  @Subscribe
  public void onPlayerInfo(CurrentPlayerInfo player) {
    if (player.getCurrentPlayer() != null) {
      updateButtonsVisibility(gameService.getCurrentGame(), gameService.getAutoJoinRequestedGameProperty().get(), player.getCurrentPlayer());
    }
  }

  private void onGameStatusChanged() {
    updateButtonsVisibility(gameService.getCurrentGame(), gameService.getAutoJoinRequestedGameProperty().get(), playerService.getCurrentPlayer().get());
  }

  private void updateButtonsVisibility(Game currentGame, Game autoJoinPrototype, Player currentPlayer) {
    JavaFxUtil.assertApplicationThread();
    boolean isCurrentGame = game != null && game.getId() == gameService.getRunningGameUid();
    boolean isOwnGame = game != null && currentPlayer != null && currentPlayer.getUsername().equals(game.getHost());
    boolean isGameProcessRunning = gameService.isGameRunning() || gameService.getRunningGameUid() != 0;
    boolean isPlayerIdle = currentPlayer != null && currentPlayer.getStatus() == PlayerStatus.IDLE;
    boolean isPlayerHosting = currentPlayer != null && currentPlayer.getStatus() == PlayerStatus.HOSTING;
    boolean isPlayerJoining = currentPlayer != null && currentPlayer.getStatus() == PlayerStatus.JOINING;
    boolean isStagingRoomOpen = game != null && game.getStatus() == GameStatus.STAGING;
    boolean isBattleRoomOpen = game != null && game.getStatus() == GameStatus.BATTLEROOM;

    joinButton.setVisible(!isGameProcessRunning && isPlayerIdle && (isStagingRoomOpen || isBattleRoomOpen));
    autoJoinButton.setVisible(!isOwnGame && !isGameProcessRunning && isPlayerIdle && !isStagingRoomOpen && !isBattleRoomOpen);
    leaveButton.setVisible(isGameProcessRunning && isCurrentGame);
    startButton.setVisible(isGameProcessRunning && isCurrentGame && (isPlayerHosting && isStagingRoomOpen || isPlayerJoining && isBattleRoomOpen));
    // Watching is normally for idle players only, but a player waiting in a staging room can still
    // watch in the browser (BrowserWatchService#isBrowserOnly) — the button stays up for them and
    // its menu drops the "in game" option.
    boolean canWatchNow = (!isGameProcessRunning && isPlayerIdle) || (browserWatchService.isBrowserOnly() && LibraryGameInfo.offersBrowserWatch(game.getFeaturedMod()));
    watchButton.setVisible(!isOwnGame && canWatchNow && !isStagingRoomOpen && !isBattleRoomOpen && game.getReplayDelaySeconds() >= 0);

    final String activatedStyleClass = "autojoin-game-button-active";
    if (autoJoinPrototype != null && this.game != null && autoJoinPrototype.getId() == this.game.getId()) {
      if ((Boolean)autoJoinButton.getUserData() == false) {
        autoJoinButton.setUserData(Boolean.TRUE);
        autoJoinButton.getStyleClass().add(activatedStyleClass);
      }
    }
    else {
      autoJoinButton.setUserData(Boolean.FALSE);
      autoJoinButton.getStyleClass().remove(activatedStyleClass);
    }
  }

  public Node getRoot() {
    return gameCardRoot;
  }

  private void updateLibraryState() {
    if (modDisplayName == null) {
      return;
    }
    gameTypeLabel.setText(modDisplayName + libraryPrompts.listSuffix(game.getLibrary()));
    gameCardRoot.setOpacity(libraryPrompts.isUnavailable(game.getLibrary()) ? 0.5 : 1);
  }

  public void setGame(Game game) {
    Assert.isNull(this.game, "Game has already been set");
    this.game = game;
    if (game.getStartTime() == null) {
      game.startTimeProperty().addListener((obs, oldValue, newValue) -> this.watchButtonController.setGame(game));
    }
    else {
      this.watchButtonController.setGame(game);
    }

    CompletableFuture<FeaturedMod> featuredModFuture = modService.getFeaturedMod(game.getFeaturedMod());
    featuredModFuture.thenAccept(featuredModBean ->
        JavaFxUtil.runLater(() -> {
          modDisplayName = game.getModDisplayName(featuredModBean.getDisplayName());
          updateLibraryState();
        })
    );
    if (game.getLibrary() != null) {
      // Library mod games are listed for everyone; the reason one cannot be joined follows the mod name, dimmed
      JavaFxUtil.addListener(libraryPrompts.snapshotProperty(), new WeakInvalidationListener(libraryListener));
    }

    CompletableFuture<List<Leaderboard>> leaderboardsFuture = this.leaderboardService.getLeaderboards();
    gameRatingTypeLabel.textProperty().bind(
        createStringBinding(() -> {
            List<Leaderboard> leaderboards = leaderboardsFuture.get();
            FeaturedMod featuredMod = featuredModFuture.get();
            return leaderboards.stream()
                .filter(lb -> lb.getTechnicalName().equals(game.getRatingType()))
                .findAny()
                .map(Leaderboard::getNameKey)
                .orElse(featuredMod.getDisplayName());
        }, game.ratingTypeProperty())
    );

    gameTypeLabel.visibleProperty().bind(game.ratingTypeProperty().isEqualTo(DEFAULT_RATING_TYPE));
    gameRatingTypeGlobalLabel.visibleProperty().bind(gameTypeLabel.visibleProperty());
    gameRatingTypeLabel.visibleProperty().bind(gameTypeLabel.visibleProperty().not());

    Optional<Player> host = playerService.getPlayerForUsername(game.getHost());
    if (host.isPresent() && playerService.isFoe(host.get().getId())) {
      gameTitleLabel.setText(String.format("%s's Game", game.getHost()));
    }
    else {
      gameTitleLabel.textProperty().bind(game.titleProperty());
    }

    // Highlight the whole title when the current player's name appears
    // in it — helps the user spot their own game at a glance in the
    // custom-games list (especially tournament titles which carry
    // "[T] X vs Y" patterns). CSS class is styled in style.css via
    // `.card-title.contains-me`.
    String currentUser = playerService.getCurrentPlayer()
        .map(Player::getUsername).orElse(null);
    if (currentUser != null) {
      Runnable applyHighlight = () -> {
        String t = gameTitleLabel.getText();
        boolean hit = t != null
            && t.toLowerCase(java.util.Locale.ROOT)
                .contains(currentUser.toLowerCase(java.util.Locale.ROOT));
        gameTitleLabel.getStyleClass().remove("contains-me");
        if (hit) {
          gameTitleLabel.getStyleClass().add("contains-me");
        }
      };
      applyHighlight.run();
      gameTitleLabel.textProperty().addListener((obs, oldV, newV) -> applyHighlight.run());
    }

    hostLabel.setText(game.getHost());
    JavaFxUtil.bind(gameMapLabel.textProperty(), game.mapNameProperty());
    gameMapLabel.visibleProperty().bind(
        game.replayDelaySecondsProperty().greaterThanOrEqualTo(0).or(
            gameService.getCurrentGameProperty().isEqualTo(game)));

    numberOfPlayersLabel.textProperty().bind(createStringBinding(
        () -> i18n.get("game.players.format", game.getNumPlayers(), game.getMaxPlayers()),
        game.numPlayersProperty(),
        game.maxPlayersProperty()
    ));
    liveReplayDelayLabel.textProperty().bind(createStringBinding(() -> {
      if (game.getReplayDelaySeconds() > 0) {
        return i18n.get("duration.seconds", game.getReplayDelaySeconds());
      } else if (game.getReplayDelaySeconds() == 0) {
        return i18n.get("liveReplay.zeroDelay");
      } else {
        return i18n.get("liveReplay.disabled");
      }}, game.replayDelaySecondsProperty()
    ));
    gameStatusLabel.textProperty().bind(createObjectBinding(() ->
        i18n.getWithDefault(game.getStatus().getString(), game.getStatus().getI18nKey()),
        game.statusProperty()
    ));
    gameStatusLabel.graphicProperty().bind(createObjectBinding(() -> {
      String themeImageFileName = game.getStatus().getThemeImageFileName();
      if (themeImageFileName != null) {
        return new ImageView(uiService.getThemeImage(game.getStatus().getThemeImageFileName()));
      }
      else {
        return null;
      }}, game.statusProperty()
    ));
    gameTimeSinceStartUpdater.play();

    ratingLabel.textProperty().bind(createStringBinding(
        () -> game.getRatingRangeString(i18n),
        game.teamsProperty(), game.minRatingProperty(), game.maxRatingProperty(), game.statusProperty()
    ));

    ObservableMap<String, String> simMods = game.getSimMods();
    modsLabel.textProperty().bind(createStringBinding(() -> getSimModsLabelContent(simMods), simMods));

    ObjectBinding<Image> tafMapPreview = createObjectBinding(
        () -> game.getLibrary() == null
            ? mapService.loadPreview(game.getFeaturedMod(), game.getMapName(), PreviewType.MINI, 10)
            : null,
        game.mapNameProperty(), game.libraryProperty()
    );
    mapImageView.backgroundLoadingImageProperty().bind(
        Bindings.when(game.libraryProperty().isNotNull())
            .then(libraryMapPreviewService.previewProperty(game))
            .otherwise(tafMapPreview));
    mapImageView.visibleProperty().bind(
        game.replayDelaySecondsProperty().greaterThanOrEqualTo(0).or(
            gameService.getCurrentGameProperty().isEqualTo(game)));

    lockIconLabel.visibleProperty().bind(game.passwordProtectedProperty());
    updateButtonsVisibility(gameService.getCurrentGame(), gameService.getAutoJoinRequestedGameProperty().get(), playerService.getCurrentPlayer().get());

    JavaFxUtil.addListener(game.statusProperty(), weakThisGameStatusListener);
    thisGameStatusInvalidationListener.invalidated(game.statusProperty());
  }

  private String getSimModsLabelContent(ObservableMap<String, String> simMods) {
    List<String> modNames = simMods.entrySet().stream()
        .limit(2)
        .map(Entry::getValue)
        .collect(Collectors.toList());

    if (simMods.size() > 2) {
      return i18n.get("game.mods.twoAndMore", modNames.get(0), simMods.size() - 1);
    }
    return Joiner.on(i18n.get("textSeparator")).join(modNames);
  }

  public void onMousePressed(MouseEvent mouseEvent) {
    Objects.requireNonNull(onSelectedListener, "onSelectedListener has not been set");
    Objects.requireNonNull(game, "gameInfoBean has not been set");
    gameCardRoot.requestFocus();
    onSelectedListener.accept(this.game);
  }

  public void onMouseReleased(MouseEvent mouseEvent) {
    Objects.requireNonNull(onSelectedListener, "onSelectedListener has not been set");
    Objects.requireNonNull(game, "gameInfoBean has not been set");
    gameCardRoot.requestFocus();

    Game currentGame = gameService.getCurrentGame();
    Game autoJoinGame = gameService.getAutoJoinRequestedGameProperty().get();
    if (currentGame != null) {
      onSelectedListener.accept(currentGame);
    }
    else if (autoJoinGame != null) {
      onSelectedListener.accept(autoJoinGame);
    }
  }

  public void onJoinButtonClicked(ActionEvent event) {
    joinGameHelper.join(game);
  }

  public void onAutoJoinButtonClicked(ActionEvent event) {
    if (this.game != null) {
      Game autoJoinPrototype = gameService.getAutoJoinRequestedGameProperty().get();
      if (autoJoinPrototype == null || autoJoinPrototype.getId() != this.game.getId()) {
        eventBus.post(new AutoJoinRequestEvent(game));
      } else {
        eventBus.post(new AutoJoinRequestEvent(null));
      }
    }
  }

  public void onLeaveButtonClicked(ActionEvent event) {
    gameService.killGame();
    String gameChannel = gameService.getInGameIrcChannel(game);
    this.chatService.leaveChannel(gameChannel);
  }

  public void onStartButtonClicked(ActionEvent event) {
    gameService.startBattleRoom();
  }
}
