package com.faforever.client.game;

import com.faforever.client.fx.Controller;
import com.faforever.client.game.GamesTilesContainerController.TilesSortingOrder;
import com.faforever.client.i18n.I18n;
import com.faforever.client.leaderboard.LeaderboardService;
import com.faforever.client.library.LibraryMapPreviewService;
import com.faforever.client.library.LibraryPrompts;
import com.faforever.client.map.MapService;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.ModService;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.AskAlwaysOrNever;
import com.faforever.client.preferences.Preferences;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import com.faforever.client.remote.domain.GameStatus;
import com.faforever.client.test.AbstractPlainJavaFxTest;
import com.faforever.client.theme.UiService;
import com.faforever.client.update.ClientConfiguration;
import ch.micheljung.fxwindow.FxStage;
import ch.micheljung.waitomo.WaitomoTheme;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.css.PseudoClass;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn.SortType;
import javafx.scene.input.Clipboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.junit.Before;
import org.junit.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class ModAnnouncementViewTest extends AbstractPlainJavaFxTest {

  private final UiService uiService = mock(UiService.class);
  private final GameService gameService = mock(GameService.class);
  private final PreferencesService preferencesService = mock(PreferencesService.class);
  private final ModService modService = mock(ModService.class);
  private final ModAnnouncementService modAnnouncementService = mock(ModAnnouncementService.class);
  private final JoinGameHelper joinGameHelper = mock(JoinGameHelper.class);
  private final ReadOnlyBooleanWrapper updating = new ReadOnlyBooleanWrapper();
  private final I18n buttonI18n = mock(I18n.class);
  private final TotalAnnihilationPrefs taPrefs = new TotalAnnihilationPrefs("taesc", null, null, AskAlwaysOrNever.ASK);
  private final List<Game> selected = new ArrayList<>();
  private ModAnnouncement announcement;
  private ObservableList<Game> games;
  private ObservableList<ModAnnouncement> announcements;
  private PrependedList<Game> listed;

  @Before
  public void setUp() {
    ClientConfiguration.Announcement configuration = new ClientConfiguration.Announcement();
    configuration.setModTechnical("taesc");
    configuration.setTitle("Mmm: Escalation 10.4 is out");
    configuration.setText("First line of news.\nSecond line, long enough that it has to wrap in the narrow detail pane.\nSee https://www.taforever.com/news for more");
    announcement = new ModAnnouncement(-1, configuration);
    games = FXCollections.observableArrayList(game(1, "Zebra"), game(2, "Apple"));
    announcements = FXCollections.observableArrayList(announcement);
    listed = new PrependedList<>(announcements, games);

    FeaturedMod featuredMod = new FeaturedMod();
    featuredMod.setTechnicalName("taesc");
    featuredMod.displayNameProperty().set("TA Escalation");
    when(modService.getFeaturedMod(anyString())).thenReturn(CompletableFuture.completedFuture(featuredMod));
    when(modService.getFeaturedModDisplayName(anyString())).thenReturn("TA Escalation");
    when(modAnnouncementService.updatingProperty()).thenReturn(updating.getReadOnlyProperty());
    when(preferencesService.getTotalAnnihilation("taesc")).thenReturn(taPrefs);
    when(preferencesService.isGameExeValid("taesc")).thenAnswer(invocation -> taPrefs.getInstalledExePath() != null);
    when(buttonI18n.get("modAnnouncement.update")).thenReturn("Auto-update");
    when(buttonI18n.get("game.create.download", "TA Escalation")).thenReturn("Install TA Escalation");
    Preferences preferences = preferences();
    when(preferencesService.getPreferences()).thenReturn(preferences);
    when(gameService.getCurrentGameProperty()).thenReturn(new SimpleObjectProperty<>());
    when(gameService.getCurrentGameStatusProperty()).thenReturn(new SimpleObjectProperty<>());
    when(gameService.getAutoJoinRequestedGameProperty()).thenReturn(new SimpleObjectProperty<>());

    GameTooltipController tooltipController = mock(GameTooltipController.class);
    when(tooltipController.getRoot()).thenReturn(new Pane());
    when(uiService.loadFxml("theme/play/game_tooltip.fxml")).thenReturn(tooltipController);
    when(uiService.createCustomTooltip(any())).thenReturn(new javafx.scene.control.Tooltip());
    // all of the client's style sheets, in its order: rows look quite different without the base theme
    getRoot().getStylesheets().setAll(
        FxStage.BASE_CSS.toExternalForm(),
        WaitomoTheme.WAITOMO_CSS.toExternalForm(),
        getThemeFileUrl("theme/colors.css").toExternalForm(),
        getThemeFileUrl("theme/icons.css").toExternalForm(),
        getThemeFileUrl("theme/style.css").toExternalForm(),
        getThemeFileUrl("theme/style_extension.css").toExternalForm());
  }

  private static Preferences preferences() {
    Preferences preferences = mock(Preferences.class);
    when(preferences.getGameListSorting()).thenReturn(FXCollections.observableArrayList());
    when(preferences.showPasswordProtectedGamesProperty()).thenReturn(new SimpleBooleanProperty());
    when(preferences.getGameTileSortingOrder()).thenReturn(TilesSortingOrder.PLAYER_DES);
    return preferences;
  }

  private static Game game(int id, String title) {
    Game game = new Game();
    game.setId(id);
    game.setTitle(title);
    game.setHost("host" + id);
    game.setFeaturedMod("taesc");
    game.setStatus(GameStatus.STAGING);
    return game;
  }

  private ModAnnouncementController loadView(String fxml) throws Exception {
    ModAnnouncementController controller = new ModAnnouncementController(modAnnouncementService, modService,
        preferencesService, buttonI18n);
    loadFxml(fxml, type -> controller);
    return controller;
  }

  private static MouseEvent press(int clickCount) {
    return new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, clickCount,
        false, false, false, false, true, false, false, false, false, true, null);
  }

  @Test
  public void staysOnTopOfTheTableHoweverItIsSorted() throws Exception {
    I18n i18n = mock(I18n.class);
    when(i18n.get("modAnnouncement.status")).thenReturn("NEWS");
    LeaderboardService leaderboardService = mock(LeaderboardService.class);
    when(leaderboardService.getLeaderboards()).thenReturn(CompletableFuture.completedFuture(List.of()));
    LibraryMapPreviewService previewService = mock(LibraryMapPreviewService.class);
    when(previewService.previewProperty(any())).thenAnswer(invocation -> new SimpleObjectProperty<>());
    LibraryPrompts libraryPrompts = mock(LibraryPrompts.class);
    when(libraryPrompts.snapshotProperty()).thenReturn(new SimpleObjectProperty<>());
    PlayerService playerService = mock(PlayerService.class);
    when(playerService.getPlayerForUsername(any())).thenReturn(Optional.empty());
    when(playerService.getCurrentPlayer()).thenReturn(Optional.empty());
    Controller<Node> previewCell = mockPreviewCell();
    when(uiService.loadFxml("theme/vault/map/map_preview_table_cell.fxml")).thenReturn(previewCell);

    GamesTableController table = new GamesTableController(mock(MapService.class), previewService, joinGameHelper,
        gameService, modService, i18n, uiService, playerService, preferencesService, leaderboardService, libraryPrompts);
    loadFxml("theme/play/games_table.fxml", type -> table);
    runOnFxThreadAndWait(() -> {
      table.setOnSelectedListener(selected::add);
      table.initializeGameTable(listed);
      table.gamesTable.setPrefSize(1300, 300);
      getRoot().getChildren().setAll(table.getRoot());
    });
    assertEquals("Mmm: Escalation 10.4 is out|Zebra|Apple", titles(table.gamesTable.getItems()));

    sortByTitle(table, SortType.ASCENDING);
    assertEquals("Mmm: Escalation 10.4 is out|Apple|Zebra", titles(table.gamesTable.getItems()));
    sortByTitle(table, SortType.DESCENDING);
    assertEquals("Mmm: Escalation 10.4 is out|Zebra|Apple", titles(table.gamesTable.getItems()));
    runOnFxThreadAndWait(() -> games.add(game(3, "Moose")));
    assertEquals("Mmm: Escalation 10.4 is out|Zebra|Moose|Apple", titles(table.gamesTable.getItems()));

    assertEquals("NEWS", table.statusColumn.getCellData(announcement));
    assertEquals(null, table.playersColumn.getCellData(announcement));
    assertEquals(null, table.averageRatingColumn.getCellData(announcement));
    assertEquals(false, table.rankedColumn.getCellData(announcement));

    runOnFxThreadAndWait(() -> {
      table.gamesTable.applyCss();
      table.gamesTable.layout();
      List<Object> framed = table.gamesTable.lookupAll(".table-row-cell").stream()
          .filter(node -> node.getPseudoClassStates().contains(PseudoClass.getPseudoClass("announcement")))
          .<Object>map(node -> ((javafx.scene.control.TableRow<?>) node).getItem())
          .toList();
      assertEquals("only the announcement's row is framed", List.of(announcement), framed);
      Region row = tableRow(table, announcement);
      assertEquals(2, row.getBorder().getStrokes().get(0).getWidths().getTop(), 0);
      assertEquals("the frame must not move the cells away from their columns",
          cellBounds(tableRow(table, games.get(0))), cellBounds(row));
      // a double click joins a game, but there is nothing to join here
      Event.fireEvent(row, press(2));
    });
    verifyNoInteractions(joinGameHelper);

    selected.clear();
    runOnFxThreadAndWait(() -> table.gamesTable.getSelectionModel().select(announcement));
    runOnFxThreadAndWait(announcements::clear);
    assertEquals("Zebra|Moose|Apple", titles(table.gamesTable.getItems()));
    runOnFxThreadAndWait(table::selectFirstRealGame);
    assertEquals(List.of(games.get(0)), selected);
    assertEquals(games.get(0), table.gamesTable.getSelectionModel().getSelectedItem());
  }

  private static Region tableRow(GamesTableController table, Game game) {
    return table.gamesTable.lookupAll(".table-row-cell").stream()
        .map(node -> (javafx.scene.control.TableRow<?>) node)
        .filter(row -> row.getItem() == game)
        .findFirst().orElseThrow();
  }

  /** Horizontal extent of each cell of a row. */
  private static List<String> cellBounds(Region row) {
    return row.getChildrenUnmodifiable().stream()
        .map(cell -> cell.getBoundsInParent().getMinX() + "-" + cell.getBoundsInParent().getMaxX())
        .collect(Collectors.toList());
  }

  @SuppressWarnings("unchecked")
  private static Controller<Node> mockPreviewCell() {
    Controller<Node> controller = mock(Controller.class);
    when(controller.getRoot()).thenAnswer(invocation -> new com.faforever.client.fx.DefaultImageView());
    return controller;
  }

  private void sortByTitle(GamesTableController table, SortType sortType) {
    runOnFxThreadAndWait(() -> {
      table.gameTitleColumn.setSortType(sortType);
      table.gamesTable.getSortOrder().setAll(List.of(table.gameTitleColumn));
      table.gamesTable.sort();
    });
    assertEquals("the table must not have rejected the sorting", 1, table.gamesTable.getSortOrder().size());
  }

  private static String titles(List<? extends Game> games) {
    return games.stream().map(Game::getTitle).collect(Collectors.joining("|"));
  }

  @Test
  public void staysOnTopOfTheTiles() throws Exception {
    ModAnnouncementController card = loadView("theme/play/mod_announcement_card.fxml");
    when(uiService.loadFxml("theme/play/mod_announcement_card.fxml")).thenReturn(card);
    when(uiService.loadFxml("theme/play/game_card.fxml")).thenAnswer(invocation -> {
      GameTileController tile = mock(GameTileController.class);
      when(tile.getRoot()).thenReturn(new Label("game"));
      return tile;
    });
    GamesTilesContainerController tiles = new GamesTilesContainerController(uiService, preferencesService, gameService);
    loadFxml("theme/play/games_tiles_container.fxml", type -> tiles);
    ComboBox<TilesSortingOrder> sorting = new ComboBox<>();
    runOnFxThreadAndWait(() -> {
      sorting.getItems().setAll(TilesSortingOrder.values());
      tiles.setOnSelectedListener(selected::add);
      tiles.createTiledFlowPane(listed, sorting);
    });
    assertTrue("a real game is preselected, not the announcement",
        !selected.isEmpty() && selected.stream().noneMatch(ModAnnouncement.class::isInstance));

    runOnFxThreadAndWait(() -> sorting.getSelectionModel().select(TilesSortingOrder.NAME_ASC));
    assertEquals("Mmm: Escalation 10.4 is out|Apple|Zebra", tileTitles(tiles));
    runOnFxThreadAndWait(() -> sorting.getSelectionModel().select(TilesSortingOrder.NAME_DES));
    runOnFxThreadAndWait(() -> games.remove(1));
    assertEquals("Mmm: Escalation 10.4 is out|Zebra", tileTitles(tiles));

    selected.clear();
    runOnFxThreadAndWait(card::onMousePressed);
    assertEquals(List.of(announcement), selected);

    runOnFxThreadAndWait(announcements::clear);
    assertEquals("Zebra", tileTitles(tiles));
  }

  private static String tileTitles(GamesTilesContainerController tiles) {
    return tiles.tiledFlowPane.getChildren().stream()
        .map(node -> ((Game) node.getUserData()).getTitle())
        .collect(Collectors.joining("|"));
  }

  /** The detail pane is reused, so an announcement without mod must not inherit anything from the one before. */
  @Test
  public void announcementWithoutModHasNeitherModNorUpdateButton() throws Exception {
    ClientConfiguration.Announcement configuration = new ClientConfiguration.Announcement();
    configuration.setTitle("Winter Cup");
    ModAnnouncement tournament = new ModAnnouncement(-2, configuration);
    ModAnnouncementController detail = loadView("theme/play/mod_announcement_detail.fxml");

    runOnFxThreadAndWait(() -> detail.setAnnouncement(announcement));
    assertTrue(detail.updateButton.isVisible() && detail.modLabel.isVisible());
    runOnFxThreadAndWait(() -> detail.setAnnouncement(tournament));
    assertTrue(detail.dismissButton.isVisible());
    assertTrue(!detail.updateButton.isVisible() && !detail.updateButton.isManaged() && !detail.modLabel.isVisible());
    assertEquals("", detail.textArea.getText());
    runOnFxThreadAndWait(() -> detail.setAnnouncement(announcement));
    assertTrue(detail.updateButton.isVisible() && detail.modLabel.isVisible());
  }

  @Test
  public void buttonOffersInstallationUntilModIsInstalled() throws Exception {
    ModAnnouncementController card = loadView("theme/play/mod_announcement_card.fxml");
    runOnFxThreadAndWait(() -> card.setAnnouncement(announcement));
    runOnFxThreadAndWait(() -> { });
    assertEquals("Install TA Escalation", card.updateButton.getText());

    taPrefs.setInstalledExePath(Path.of("TotalA.exe"));
    runOnFxThreadAndWait(() -> { });
    assertEquals("Auto-update", card.updateButton.getText());
  }

  @Test
  public void showsWholeTextAndButtonsWork() throws Exception {
    ModAnnouncementController card = loadView("theme/play/mod_announcement_card.fxml");
    ModAnnouncementController detail = loadView("theme/play/mod_announcement_detail.fxml");
    runOnFxThreadAndWait(() -> {
      card.setAnnouncement(announcement);
      detail.setAnnouncement(announcement);
      detail.announcementRoot.setPrefWidth(250);
      detail.announcementRoot.setMaxWidth(250);
      getRoot().getChildren().setAll(new VBox(20, card.getRoot(), detail.getRoot()));
      getRoot().applyCss();
      getRoot().layout();
    });
    assertEquals("TA Escalation", detail.modLabel.getText());
    // The text area learns its height only after its first layout. Lay out a few more times: it must settle.
    for (int i = 0; i < 3; i++) {
      runOnFxThreadAndWait(() -> {
        getRoot().applyCss();
        getRoot().layout();
      });
    }
    assertTrue("the whole text is visible without scrolling", detail.textArea.lookupAll(".scroll-bar").stream().noneMatch(Node::isVisible));
    double textHeight = detail.textArea.lookup(".text").getLayoutBounds().getHeight();
    assertTrue("as tall as its text, no more", textHeight > 60 && detail.textArea.getHeight() >= textHeight && detail.textArea.getHeight() < textHeight + 10);

    runOnFxThreadAndWait(() -> {
      String url = "https://www.taforever.com/news";
      int start = detail.textArea.getText().indexOf(url);
      detail.textArea.selectRange(start, start + url.length());
      detail.textArea.copy();
      assertEquals(url, Clipboard.getSystemClipboard().getString());
      detail.updateButton.fire();
    });
    verify(modAnnouncementService).requestUpdate(announcement);
    runOnFxThreadAndWait(() -> card.dismissButton.fire());
    verify(modAnnouncementService).dismiss(announcement);

    runOnFxThreadAndWait(() -> updating.set(true));
    assertTrue(card.updateButton.isDisabled() && detail.updateButton.isDisabled());
  }
}
