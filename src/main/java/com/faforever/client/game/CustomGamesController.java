package com.faforever.client.game;

import com.faforever.client.fx.AbstractViewController;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.galacticwar.GwMapSelectStrategy;
import com.faforever.client.game.GamesTilesContainerController.TilesSortingOrder;
import com.faforever.client.i18n.I18n;
import com.faforever.client.library.LibraryGameInfo;
import com.faforever.client.main.event.HostGameEvent;
import com.faforever.client.main.event.NavigateEvent;
import com.faforever.client.main.event.OpenGalacticWarEvent;
import com.faforever.client.main.event.SelectGalacticWarMapEvent;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.remote.FafService;
import com.faforever.client.remote.domain.GameType;
import com.faforever.client.theme.UiService;
import com.faforever.client.ui.dialog.Dialog;
import com.google.common.annotations.VisibleForTesting;
import com.google.common.eventbus.EventBus;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.util.StringConverter;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;
import java.util.function.Predicate;

@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Slf4j
public class CustomGamesController extends AbstractViewController<Node> {

  // A Library mod game never has a map archive: its map is not an HPI the TAF maptool can read, so the host's
  // MapDetails option is empty and the server never learns an archive. It is listed all the same.
  static final Predicate<Game> CUSTOM_GAMES_PREDICATE = gameInfoBean ->
      (gameInfoBean.getGameType() != GameType.MATCHMAKER || gameInfoBean.isInProgress()) &&
          (gameInfoBean.getReplayDelaySeconds() >= 0 || gameInfoBean.isOpen()) &&
          (gameInfoBean.getNumPlayers() > 1 || gameInfoBean.isOpen()) &&
          (gameInfoBean.getMapArchiveName() != null || LibraryGameInfo.isLibraryMod(gameInfoBean.getFeaturedMod()));

  private final UiService uiService;
  private final GameService gameService;
  private final PreferencesService preferencesService;
  private final FafService fafService;
  private final EventBus eventBus;
  private final I18n i18n;
  private final ModAnnouncementService modAnnouncementService;

  private GamesTableController gamesTableController;

  public ToggleButton tableButton;
  public ToggleButton tilesButton;
  public ToggleGroup viewToggleGroup;
  public Button createGameButton;
  public Pane gameViewContainer;
  public StackPane gamesRoot;
  public ComboBox<TilesSortingOrder> chooseSortingTypeChoiceBox;
  public StackPane createGameDialogRoot;

  @VisibleForTesting
  FilteredList<Game> filteredItems;
  /** Mod announcements followed by {@link #filteredItems}. The views only listen to it weakly, so it has to live here. */
  private ObservableList<Game> listedItems;

  public CheckBox showPasswordProtectedGamesCheckBox;
  private final ChangeListener<Boolean> filterConditionsChangedListener = (observable, oldValue, newValue) -> updateFilteredItems();
  private GamesTilesContainerController gamesTilesContainerController;

  private Dialog createGameDialog;
  private CreateGameController createGameController;
  private Consumer<Game> onSelectedListener;
  private boolean eventBusRegistered = false;

  public static CustomGamesController getController(Node node) {
    Object controller;
    do {
      controller = node.getUserData();
      node = node.getParent();
    } while (controller == null && node != null);
    return (CustomGamesController) controller;
  }

  public CustomGamesController(UiService uiService, GameService gameService, PreferencesService preferencesService, FafService fafService,
                               EventBus eventBus, I18n i18n, ModAnnouncementService modAnnouncementService) {
    this.uiService = uiService;
    this.gameService = gameService;
    this.preferencesService = preferencesService;
    this.fafService = fafService;
    this.eventBus = eventBus;
    this.i18n = i18n;
    this.modAnnouncementService = modAnnouncementService;
  }

  public void setCreateGameDialogRoot(StackPane root) {
    this.createGameDialogRoot = root;
  }

  public void initialize() {
    this.createGameDialogRoot = this.gamesRoot;
    gameService.runningGameUidProperty().addListener((obs,oldValue,newValue) -> JavaFxUtil.runLater(() ->
        createGameButton.setDisable(newValue != null && newValue.longValue() > 0)));

    getRoot().sceneProperty().addListener((observable, oldValue, newValue) -> {
      if (newValue == null) {
        createGameButton.disableProperty().unbind();
      }
    });

    chooseSortingTypeChoiceBox.setVisible(false);
    chooseSortingTypeChoiceBox.managedProperty().bind(chooseSortingTypeChoiceBox.visibleProperty());
    chooseSortingTypeChoiceBox.getItems().addAll(TilesSortingOrder.values());
    chooseSortingTypeChoiceBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(TilesSortingOrder tilesSortingOrder) {
        return tilesSortingOrder == null ? "null" : i18n.get(tilesSortingOrder.getDisplayNameKey());
      }

      @Override
      public TilesSortingOrder fromString(String string) {
        throw new UnsupportedOperationException("Not supported");
      }
    });

    JavaFxUtil.bindBidirectional(showPasswordProtectedGamesCheckBox.selectedProperty(), preferencesService.getPreferences().showPasswordProtectedGamesProperty());

    ObservableList<Game> games = gameService.getGames();
    filteredItems = new FilteredList<>(games, getGamePredicate());
    listedItems = new PrependedList<>(modAnnouncementService.getAnnouncements(), filteredItems);
    updateFilteredItems();

    JavaFxUtil.addListener(preferencesService.getPreferences().showPasswordProtectedGamesProperty(), new WeakChangeListener<>(filterConditionsChangedListener));

    if (tilesButton.getId().equals(preferencesService.getPreferences().getGamesViewMode())) {
      viewToggleGroup.selectToggle(tilesButton);
      tilesButton.getOnAction().handle(null);
    } else {
      viewToggleGroup.selectToggle(tableButton);
      tableButton.getOnAction().handle(null);
    }
    viewToggleGroup.selectedToggleProperty().addListener((observable, oldValue, newValue) -> {
      if (newValue == null) {
        if (oldValue != null) {
          viewToggleGroup.selectToggle(oldValue);
        } else {
          viewToggleGroup.selectToggle(viewToggleGroup.getToggles().get(0));
        }
        return;
      }
      preferencesService.getPreferences().setGamesViewMode(((ToggleButton) newValue).getId());
      preferencesService.storeInBackground();
    });

    eventBus.register(this);
    eventBusRegistered = true;
  }

  public void setOnSelectedListener(Consumer<Game> onSelectedListener) {
    this.onSelectedListener = onSelectedListener;
    if (this.gamesTilesContainerController != null) {
      this.gamesTilesContainerController.setOnSelectedListener(onSelectedListener);
    }
    if (this.gamesTableController != null) {
      this.gamesTableController.setOnSelectedListener(onSelectedListener);
    }
  }

  /** Selects the game the user is in or waiting for, otherwise the first one in the visible view, if there is any. */
  public void selectDefaultGame() {
    Game currentGame = gameService.getCurrentGame();
    Game autoJoinGame = gameService.getAutoJoinRequestedGameProperty().get();
    if (currentGame != null || autoJoinGame != null) {
      onSelectedListener.accept(currentGame != null ? currentGame : autoJoinGame);
    }
    else if (gamesTableController != null && gameViewContainer.getChildren().contains(gamesTableController.getRoot())) {
      gamesTableController.selectFirstRealGame();
    }
    else if (gamesTilesContainerController != null) {
      gamesTilesContainerController.selectFirstGame();
    }
  }

  @Override
  protected void onDisplay(NavigateEvent navigateEvent) {
    if (!eventBusRegistered) {
      eventBus.register(this);
      eventBusRegistered = true;
    }
    if (navigateEvent instanceof HostGameEvent hostGameEvent) {
      onCreateGame(hostGameEvent.getMapFolderName(), hostGameEvent.getContextGame(), hostGameEvent);
    }
    else if (navigateEvent instanceof SelectGalacticWarMapEvent selectGalacticWarMapEvent) {
      onSelectGalacticWarMapEvent(selectGalacticWarMapEvent);
    }
    updateFilteredItems();
  }

  private void updateFilteredItems() {
    preferencesService.storeInBackground();
    filteredItems.setPredicate(getGamePredicate());
  }

  private Predicate<Game> getGamePredicate() {
    boolean showPasswordProtectedGames = showPasswordProtectedGamesCheckBox.isSelected();
    return CUSTOM_GAMES_PREDICATE.and(gameInfoBean -> (showPasswordProtectedGames || !gameInfoBean.isPasswordProtected()));
  }

  public void onCreateGameButtonClicked() {
    onCreateGame(null, null, null);
  }

  private void onCreateGame(@Nullable String mapFolderName, @Nullable Game contextGame,
                              @Nullable HostGameEvent hostGameEvent) {
    if (createGameController == null) {
      createGameController = uiService.loadFxml("theme/play/create_game.fxml");
    }
    createGameController.setContextGame(contextGame);
    createGameController.recheckLibrary();
    createGameController.setSelectingGalacticWarMap(null);

    if (mapFolderName != null) {
      createGameController.resetMapSearch();
    }

    Pane root = createGameController.getRoot();

    String title = i18n.get("games.create");
    switch(createGameController.getInteractionLevel()) {
      case "UPDATE":
        title = i18n.get("games.changeSettings");
        break;
      case "UPDATE_GW":
        title = i18n.get("games.changeSettings");
        break;
      case "BROWSE":
        title = i18n.get("games.browseMaps");
        break;
    }
    createGameDialog = uiService.showInDialog(createGameDialogRoot, root, title);
    createGameController.setOnCloseButtonClickedListener(() -> createGameDialog.close());
    createGameController.setGameTitle();

    // Apply tournament-game presets first — this may switch the featured mod which
    // triggers an asynchronous reload of the installed-maps list. selectMapWhenAvailable
    // (below) installs a one-shot listener that selects the map as soon as it appears.
    if (hostGameEvent != null) {
      createGameController.applyHostGamePresets(hostGameEvent);
    }

    if (mapFolderName != null) {
      createGameController.selectMapWhenAvailable(mapFolderName);
    }

    root.requestFocus();
  }

  private void onSelectGalacticWarMapEvent(SelectGalacticWarMapEvent selectGalacticWarMapEvent) {
    if (createGameController == null) {
      createGameController = uiService.loadFxml("theme/play/create_game.fxml");
    }

    createGameController.resetMapSearch();
    createGameController.recheckLibrary();
    createGameController.setRankedEnabled(true);
    createGameController.setSelectedMod(selectGalacticWarMapEvent.getPlanet().getModTechnical())
        .thenRun(() -> {
          if (selectGalacticWarMapEvent.getMapSelectStrategy() == GwMapSelectStrategy.MAP_POOL) {
            createGameController.setSelectedMapPool(selectGalacticWarMapEvent.getMapSelectMMQId());
          }
          else {
            createGameController.setMapSearch(selectGalacticWarMapEvent.getMapSelectRegexes());
          }
        });

    Pane root = createGameController.getRoot();
    String title = i18n.get("planet_detail.set_map");
    createGameDialog = uiService.showInDialog(createGameDialogRoot, root, title);
    createGameController.setSelectingGalacticWarMap(selectGalacticWarMapEvent);
    createGameController.setOnCloseButtonClickedListener(() -> {
      eventBus.post(new OpenGalacticWarEvent());
      createGameDialog.close();
    });
    root.requestFocus();
  }

  public Node getRoot() {
    return gamesRoot;
  }

  public void onTableButtonClicked() {
    if (gamesTableController == null) {
      gamesTableController = uiService.loadFxml("theme/play/games_table.fxml");
      gamesTableController.setOnSelectedListener(this.onSelectedListener);
      gamesTableController.initializeGameTable(listedItems);
      Node root = gamesTableController.getRoot();
      populateContainer(root);
    }
    else {
      gameViewContainer.getChildren().setAll(gamesTableController.getRoot());
    }
  }

  private void populateContainer(Node root) {
    chooseSortingTypeChoiceBox.setVisible(false);
    gameViewContainer.getChildren().setAll(root);
    AnchorPane.setBottomAnchor(root, 0d);
    AnchorPane.setLeftAnchor(root, 0d);
    AnchorPane.setRightAnchor(root, 0d);
    AnchorPane.setTopAnchor(root, 0d);
  }

  public void onTilesButtonClicked() {
    if (gamesTilesContainerController == null) {
      gamesTilesContainerController = uiService.loadFxml("theme/play/games_tiles_container.fxml");
      Node root = gamesTilesContainerController.getRoot();
      populateContainer(root);
      gamesTilesContainerController.setOnSelectedListener(this.onSelectedListener);
      gamesTilesContainerController.createTiledFlowPane(listedItems, chooseSortingTypeChoiceBox);
    }
    else {
      gameViewContainer.getChildren().setAll(gamesTilesContainerController.getRoot());
    }
  }

  @VisibleForTesting
  void setFilteredList(ObservableList<Game> games) {
    filteredItems = new FilteredList<>(games, s -> true);
  }

  @Override
  public void onHide() {
    if (eventBusRegistered) {
      eventBus.unregister(this);
      eventBusRegistered = false;
    }
    // Hide all games to free up memory
    filteredItems.setPredicate(game -> false);
  }
}
