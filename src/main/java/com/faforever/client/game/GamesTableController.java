package com.faforever.client.game;

import com.faforever.client.fx.Controller;
import com.faforever.client.fx.DecimalCell;
import com.faforever.client.fx.IconCell;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.fx.StringCell;
import com.faforever.client.i18n.I18n;
import com.faforever.client.leaderboard.Leaderboard;
import com.faforever.client.leaderboard.LeaderboardService;
import com.faforever.client.library.LibraryMapPreviewService;
import com.faforever.client.library.LibraryPrompts;
import com.faforever.client.map.MapService;
import com.faforever.client.map.MapService.PreviewType;
import com.faforever.client.mod.ModService;
import com.faforever.client.player.Player;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.remote.domain.GameStatus;
import com.faforever.client.remote.domain.RatingRange;
import com.faforever.client.theme.UiService;
import javafx.beans.Observable;
import javafx.beans.InvalidationListener;
import javafx.beans.WeakInvalidationListener;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.beans.value.WeakChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.SortEvent;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableColumn.CellDataFeatures;
import javafx.scene.control.TableColumn.SortType;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.util.Pair;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.text.DecimalFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.faforever.client.leaderboard.LeaderboardService.DEFAULT_RATING_TYPE;

@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@Component
@RequiredArgsConstructor
public class GamesTableController implements Controller<Node> {
  /** Lets the style sheet mark the row of a {@link ModAnnouncement}. */
  private static final PseudoClass ANNOUNCEMENT = PseudoClass.getPseudoClass("announcement");

  private final MapService mapService;
  private final LibraryMapPreviewService libraryMapPreviewService;
  private final JoinGameHelper joinGameHelper;
  private final GameService gameService;
  private final ModService modService;
  private final I18n i18n;
  private final UiService uiService;
  private final PlayerService playerService;
  private final PreferencesService preferencesService;
  private final LeaderboardService leaderboardService;
  private final LibraryPrompts libraryPrompts;
  public TableView<Game> gamesTable;
  public TableColumn<Game, Image> mapPreviewColumn;
  public TableColumn<Game, String> modsColumn;
  public TableColumn<Game, Boolean> rankedColumn;
  public TableColumn<Game, String> statusColumn;
  public TableColumn<Game, String> gameTitleColumn;
  public TableColumn<Game, PlayerFill> playersColumn;
  public TableColumn<Game, Double> averageRatingColumn;
  public TableColumn<Game, RatingRange> ratingRangeColumn;
  public TableColumn<Game, String> hostColumn;
  public TableColumn<Game, Boolean> passwordProtectionColumn;
  public TableColumn<Game, String> coopMissionName;
  private final ChangeListener<Boolean> showPasswordProtectedGamesChangedListener = (observable, oldValue, newValue) -> passwordProtectionColumn.setVisible(newValue);
  private GameTooltipController gameTooltipController;
  private Tooltip tooltip;
  private Consumer<Game> onSelectedListener;

  public Node getRoot() {
    return gamesTable;
  }

  public void setOnSelectedListener(Consumer<Game> onSelectedListener) {
    this.onSelectedListener = onSelectedListener;
  }

  public void initializeGameTable(ObservableList<Game> games) {
    initializeGameTable(games, null, true);
  }

  public void initializeGameTable(ObservableList<Game> games, Function<String, String> coopMissionNameProvider, boolean listenToFilterPreferences) {

    gameTooltipController = uiService.loadFxml("theme/play/game_tooltip.fxml");
    tooltip = uiService.createCustomTooltip(gameTooltipController.getRoot());
    tooltip.showingProperty().addListener((observable, oldValue, newValue) -> {
      if (newValue) {
        gameTooltipController.displayGame();
      } else {
        gameTooltipController.setGame(null);
      }
    });

    SortedList<Game> sortedList = new SortedList<>(games);
    // Unsorted, the announcements already come first
    sortedList.comparatorProperty().bind(Bindings.createObjectBinding(
        () -> gamesTable.getComparator() == null ? null
            : ModAnnouncement.announcementsFirst(Function.identity(), gamesTable.getComparator()),
        gamesTable.comparatorProperty()));
    // The default policy insists on the table's own comparator; here the binding above has already done the sorting
    gamesTable.setSortPolicy(table -> true);
    gamesTable.setPlaceholder(new Label(i18n.get("games.noGamesAvailable")));
    gamesTable.setRowFactory(param1 -> gamesRowFactory());
    gamesTable.setItems(sortedList);

    applyLastSorting(gamesTable);
    gamesTable.setOnSort(this::onColumnSorted);

    JavaFxUtil.addListener(sortedList, (Observable observable) -> JavaFxUtil.runLater(this::selectCurrentGame));
    selectCurrentGame();

    passwordProtectionColumn.setCellValueFactory(param -> param.getValue().passwordProtectedProperty());
    passwordProtectionColumn.setCellFactory(param -> passwordIndicatorColumn());
    passwordProtectionColumn.setVisible(preferencesService.getPreferences().isShowPasswordProtectedGames());
    mapPreviewColumn.setCellFactory(param -> new MapPreviewTableCell(uiService).setDefaultImage(
        uiService.getThemeImage(UiService.UNKNOWN_MAP_IMAGE)));

    mapPreviewColumn.setCellValueFactory(param -> {
      Game game = param.getValue();
      ObjectProperty<Image> libraryPreview = libraryMapPreviewService.previewProperty(game);
      ObjectBinding<Image> tafMapPreview = Bindings.createObjectBinding(
          () -> game.getReplayDelaySeconds() >= 0 && game.getLibrary() == null
            ? mapService.loadPreview(game.getFeaturedMod(), game.getMapName(), PreviewType.MINI, 10)
            : null,
          game.mapNameProperty(), game.replayDelaySecondsProperty(), game.libraryProperty()
      );
      ObjectBinding<Image> libraryMapPreview = Bindings.createObjectBinding(
          () -> game.getReplayDelaySeconds() >= 0 ? libraryPreview.get() : null,
          game.replayDelaySecondsProperty(), libraryPreview);
      return Bindings.when(game.libraryProperty().isNotNull()).then(libraryMapPreview).otherwise(tafMapPreview);
    });

    gameTitleColumn.setCellValueFactory(param -> {
      Optional<Player> host = playerService.getPlayerForUsername(param.getValue().getHost());
      if (host.isPresent() && playerService.isFoe(host.get().getId())) {
        return new SimpleStringProperty(String.format("%s's Game", param.getValue().getHost()));
      }
      else {
        return param.getValue().titleProperty();
      }
    });
    // Highlight the title cell when it contains the current player's
    // username (matches GameTileController's card-view behaviour so
    // your own games stand out at a glance).
    String currentUser = playerService.getCurrentPlayer()
        .map(Player::getUsername).orElse(null);
    gameTitleColumn.setCellFactory(param -> new javafx.scene.control.TableCell<Game, String>() {
      @Override
      protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty);
        getStyleClass().remove("contains-me");
        if (empty || item == null) {
          setText(null);
        } else {
          setText(item);
          if (currentUser != null
              && item.toLowerCase(java.util.Locale.ROOT)
                  .contains(currentUser.toLowerCase(java.util.Locale.ROOT))) {
            getStyleClass().add("contains-me");
          }
        }
      }
    });
    playersColumn.setCellValueFactory(param -> Bindings.createObjectBinding(
        () -> param.getValue() instanceof ModAnnouncement ? null : new PlayerFill(param.getValue().getNumPlayers(), param.getValue().getMaxPlayers()),
        param.getValue().numPlayersProperty(), param.getValue().maxPlayersProperty())
    );
    playersColumn.setCellFactory(param -> playersCell());
    statusColumn.setCellValueFactory(param -> Bindings.createStringBinding(
        () -> {
          if (param.getValue() instanceof ModAnnouncement) {
            return i18n.get("modAnnouncement.status");
          }
          GameStatus status = param.getValue().getStatus();
          return status != null ? i18n.getWithDefault(status.getString(), status.getI18nKey()) : "";
        },
        param.getValue().statusProperty()
    ));
    // Mirror GameTileController.gameStatusLabel: text plus the same
    // theme-image indicator next to it. Pull the Game from the row
    // rather than a separate value-factory so status changes on an
    // existing row naturally trigger updateItem via the string binding.
    statusColumn.setCellFactory(param -> new javafx.scene.control.TableCell<Game, String>() {
      @Override
      protected void updateItem(String item, boolean empty) {
        super.updateItem(item, empty);
        if (empty || item == null) {
          setText(null);
          setGraphic(null);
          return;
        }
        setText(item);
        Game game = (getTableRow() != null) ? (Game) getTableRow().getItem() : null;
        GameStatus status = game != null ? game.getStatus() : null;
        String fn = status != null ? status.getThemeImageFileName() : null;
        if (fn != null) {
          setGraphic(new javafx.scene.image.ImageView(uiService.getThemeImage(fn)));
        } else {
          setGraphic(null);
        }
      }
    });
    ratingRangeColumn.setCellValueFactory(param -> {
      Game game = param.getValue();
      return Bindings.createObjectBinding(() -> new RatingRange(game.getMinRating(), game.getMaxRating()),
          game.minRatingProperty(), game.maxRatingProperty());
    });
    ratingRangeColumn.setCellFactory(param -> ratingTableCell());
    hostColumn.setCellValueFactory(param -> param.getValue().hostProperty());
    hostColumn.setCellFactory(param -> new StringCell<>(String::toString));
    modsColumn.setCellValueFactory(this::modCell);
    modsColumn.setCellFactory(param -> new StringCell<>(String::toString));
    rankedColumn.setCellValueFactory(param -> param.getValue().ratingTypeProperty().isEqualTo(DEFAULT_RATING_TYPE).not());
    rankedColumn.setCellFactory(param -> rankedIndicatorColumn());
    coopMissionName.setVisible(coopMissionNameProvider != null);

    if (averageRatingColumn != null) {
      leaderboardService.getLeaderboards().thenAccept(leaderBoards -> {
        Set<String> visibleLeaderboards = leaderBoards.stream()
            .map(Leaderboard::getTechnicalName)
            .collect(Collectors.toSet());
          averageRatingColumn.setCellValueFactory(param -> Bindings.createObjectBinding(() -> {
            boolean isVisibleRatingType = !(param.getValue() instanceof ModAnnouncement) && visibleLeaderboards.contains(param.getValue().getRatingType());
            return isVisibleRatingType ? param.getValue().getAverageRating() : null;
          }, param.getValue().ratingTypeProperty(), param.getValue().averageRatingProperty()));
          averageRatingColumn.setCellFactory(param -> new DecimalCell<>(
              new DecimalFormat("0"),
              number -> Math.round(number / 100.0) * 100.0)
          );
      });
    }

    if (coopMissionNameProvider != null) {
      coopMissionName.setCellFactory(param -> new StringCell<>(name -> name));
      coopMissionName.setCellValueFactory(param -> new SimpleObjectProperty<>(coopMissionNameProvider.apply(param.getValue().getMapName())));
    }

    gamesTable.setOnMousePressed(e -> onSelectedListener.accept(gamesTable.getSelectionModel().selectedItemProperty().get()));

    gamesTable.setOnMouseReleased(e -> {
      Game currentGame = gameService.getCurrentGame();
      Game autoJoinGame = gameService.getAutoJoinRequestedGameProperty().get();
      if (currentGame != null) {
        onSelectedListener.accept(currentGame);
        gamesTable.getSelectionModel().select(currentGame);
      }
      else if (autoJoinGame != null) {
        onSelectedListener.accept(autoJoinGame);
        gamesTable.getSelectionModel().select(autoJoinGame);
      }
    });

    //bindings do not work as that interferes with some bidirectional bindings in the TableView itself
    if (listenToFilterPreferences && coopMissionNameProvider == null) {
      passwordProtectionColumn.setVisible(preferencesService.getPreferences().isShowPasswordProtectedGames());
      JavaFxUtil.addListener(preferencesService.getPreferences().showPasswordProtectedGamesProperty(), new WeakChangeListener<>(showPasswordProtectedGamesChangedListener));
    }
  }

  private void applyLastSorting(TableView<Game> gamesTable) {
    final Map<String, SortType> lookup = new HashMap<>();
    final ObservableList<TableColumn<Game, ?>> sortOrder = gamesTable.getSortOrder();
    preferencesService.getPreferences().getGameListSorting().forEach(sorting -> lookup.put(sorting.getKey(), sorting.getValue()));
    sortOrder.clear();
    gamesTable.getColumns().forEach(gameTableColumn -> {
      if (lookup.containsKey(gameTableColumn.getId())) {
        gameTableColumn.setSortType(lookup.get(gameTableColumn.getId()));
        sortOrder.add(gameTableColumn);
      }
    });
  }

  private void onColumnSorted(@NotNull SortEvent<TableView<Game>> event) {
    List<Pair<String, SortType>> sorters = event.getSource().getSortOrder()
        .stream()
        .map(column -> new Pair<>(column.getId(), column.getSortType()))
        .collect(Collectors.toList());

    preferencesService.getPreferences().getGameListSorting().setAll(sorters);
    preferencesService.storeInBackground();
  }

  @NotNull
  private ObservableValue<String> modCell(CellDataFeatures<Game, String> param) {
    String modTechnical = param.getValue().getFeaturedMod();
    Game game = param.getValue();
    if (game instanceof ModAnnouncement announcement && !announcement.hasMod()) {
      return new SimpleStringProperty("");
    }
    String displayName = game.getModDisplayName(modService.getFeaturedModDisplayName(modTechnical));
    if (game.getLibrary() == null) {
      return new SimpleStringProperty(displayName);
    }
    // Library mod games are listed for everyone; the reason a game cannot be joined (or a version hint) follows the name
    return Bindings.createStringBinding(() -> displayName + libraryPrompts.listSuffix(game.getLibrary()),
        game.libraryProperty(), libraryPrompts.snapshotProperty());
  }

  private void selectFirstGame() {
    TableView.TableViewSelectionModel<Game> selectionModel = gamesTable.getSelectionModel();
    if (selectionModel.getSelectedItem() == null && !gamesTable.getItems().isEmpty()) {
      JavaFxUtil.runLater(() -> selectionModel.select(0));
    }
  }

  /** Selects the topmost game that isn't an announcement, as if the user had clicked it. */
  void selectFirstRealGame() {
    gamesTable.getItems().stream()
        .filter(game -> !(game instanceof ModAnnouncement))
        .findFirst()
        .ifPresent(game -> {
          gamesTable.getSelectionModel().clearSelection();
          gamesTable.getSelectionModel().select(game);
          onSelectedListener.accept(game);
        });
  }

  private void selectCurrentGame() {
    TableView.TableViewSelectionModel<Game> selectionModel = gamesTable.getSelectionModel();
    Game currentGame = gameService.getCurrentGame();
    Game autoJoinGame = gameService.getAutoJoinRequestedGameProperty().get();
    if (currentGame != null && gamesTable.getItems().contains(currentGame)) {
      selectionModel.select(currentGame);
    }
    else if (autoJoinGame != null) {
      onSelectedListener.accept(autoJoinGame);
    }
    else {
      selectFirstGame();
    }
  }

  @NotNull
  private TableRow<Game> gamesRowFactory() {
    TableRow<Game> row = new TableRow<>() {
      private final InvalidationListener libraryListener = observable -> JavaFxUtil.runLater(this::greyOutIfUnjoinable);

      {
        JavaFxUtil.addListener(libraryPrompts.snapshotProperty(), new WeakInvalidationListener(libraryListener));
      }

      @Override
      protected void updateItem(Game game, boolean empty) {
        super.updateItem(game, empty);
        if (empty || game == null || game instanceof ModAnnouncement) {
          setTooltip(null);
        } else {
          setTooltip(tooltip);
        }
        pseudoClassStateChanged(ANNOUNCEMENT, !empty && game instanceof ModAnnouncement);
        greyOutIfUnjoinable();
      }

      /** A Library mod game this player's Open Annihilation cannot play is shown dimmed. */
      private void greyOutIfUnjoinable() {
        Game game = getItem();
        setOpacity(!isEmpty() && game != null && libraryPrompts.isUnavailable(game.getLibrary()) ? 0.5 : 1);
      }
    };
    row.setOnMouseClicked(event -> {
      if (event.getClickCount() == 2 && !(row.getItem() instanceof ModAnnouncement)) {
        Game game = row.getItem();
        joinGameHelper.join(game);
      }
    });
    row.setOnMouseEntered(event -> {
      if (row.getItem() == null || row.getItem() instanceof ModAnnouncement) {
        return;
      }
      Game game = row.getItem();
      gameTooltipController.setGame(game);
      if (tooltip.isShowing()) {
        gameTooltipController.displayGame();
      }
    });
    return row;
  }

  private TableCell<Game, Boolean> passwordIndicatorColumn() {
    return new IconCell<>(
        isPasswordProtected -> isPasswordProtected ? "lock-icon" : "");
  }

  private TableCell<Game, Boolean> rankedIndicatorColumn() {
    return new IconCell<>(
        enabled -> enabled ? "icon-trophy" : "");
  }

  private TableCell<Game, PlayerFill> playersCell() {
    return new StringCell<>(playerFill -> i18n.get("game.players.format",
        playerFill.getPlayers(), playerFill.getMaxPlayers()));
  }

  private TableCell<Game, RatingRange> ratingTableCell() {
    return new StringCell<>(ratingRange -> {
      if (ratingRange.getMin() == null && ratingRange.getMax() == null) {
        return "";
      }

      if (ratingRange.getMin() != null && ratingRange.getMax() != null) {
        return i18n.get("game.ratingFormat.minMax", ratingRange.getMin(), ratingRange.getMax());
      }

      if (ratingRange.getMin() != null) {
        return i18n.get("game.ratingFormat.minOnly", ratingRange.getMin());
      }

      return i18n.get("game.ratingFormat.maxOnly", ratingRange.getMax());
    });
  }
}
