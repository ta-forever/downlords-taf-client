package com.faforever.client.game;

import com.faforever.client.fa.FaStrings;
import com.faforever.client.fx.Controller;
import com.faforever.client.fx.DualStringListCell;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.fx.PlatformService;
import com.faforever.client.fx.StringListCell;
import com.faforever.client.i18n.I18n;
import com.faforever.client.main.event.HostGameEvent;
import com.faforever.client.main.event.SelectGalacticWarMapEvent;
import com.faforever.client.map.MapBean;
import com.faforever.client.map.MapBean.Type;
import com.faforever.client.map.MapService;
import com.faforever.client.map.MapService.PreviewOverlayType;
import com.faforever.client.map.MapService.PreviewType;
import com.faforever.client.map.MapSize;
import com.faforever.client.library.LibraryGameInfo;
import com.faforever.client.library.LibraryMapPreviewService;
import com.faforever.client.library.LibraryMod;
import com.faforever.client.library.LibraryPrompts;
import com.faforever.client.library.LibrarySnapshot;
import com.faforever.client.library.LibraryService;
import com.faforever.client.library.OaContentListing.ListedMap;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.ModService;
import com.faforever.client.notification.Action;
import com.faforever.client.notification.ImmediateNotification;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.notification.Severity;
import com.faforever.client.player.Player;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.LastGamePrefs;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import com.faforever.client.remote.FafService;
import com.faforever.client.remote.domain.GameStatus;
import com.faforever.client.teammatchmaking.MatchmakingQueue;
import com.faforever.client.theme.UiService;
import com.faforever.client.ui.preferences.event.GameDirectoryChooseEvent;
import com.google.common.eventbus.EventBus;
import com.google.common.annotations.VisibleForTesting;
import com.google.common.base.Strings;
import javafx.application.Platform;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.StringBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.css.PseudoClass;
import javafx.event.ActionEvent;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.MultipleSelectionModel;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundImage;
import javafx.scene.layout.BackgroundSize;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import ch.micheljung.fxwindow.FxStage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.maven.artifact.versioning.ComparableVersion;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static com.faforever.client.leaderboard.LeaderboardService.DEFAULT_RATING_TYPE;
import static com.faforever.client.net.ConnectionState.CONNECTED;
import static java.util.Arrays.asList;
import static java.util.Collections.emptySet;
import static javafx.scene.layout.BackgroundPosition.CENTER;
import static javafx.scene.layout.BackgroundRepeat.NO_REPEAT;

@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
@Slf4j
public class CreateGameController implements Controller<Pane> {

  public Button mapPreviewContextButton;
  public HBox enforceRankingContainer;
  public HBox rankingRangeContainer;
  String ALL_MAPS_PSUEDO_QUEUE_NAME_KEY = "games.create.mappool.allmaps";

  public static final String STYLE_CLASS_DUAL_LIST_CELL = "create-game-dual-list-cell";
  public static final PseudoClass PSEUDO_CLASS_INVALID = PseudoClass.getPseudoClass("invalid");
  private static final int MAX_RATING_LENGTH = 4;
  private static final double SHORT_COMBO_BOX_POPUP_CELL_HEIGHT = 32;
  private static final double SHORT_COMBO_BOX_POPUP_EXTRA_HEIGHT = 2;
  private static final double WIND_SPEED_DISPLAY_SCALE = 166.6;
  private static final int MAX_WIND_SPEED = 30;
  private final MapService mapService;
  private final ModService modService;
  private final GameService gameService;
  private final PlayerService playerService;
  private final PreferencesService preferencesService;
  private final I18n i18n;
  private final NotificationService notificationService;
  private final FafService fafService;
  private final UiService uiService;
  private final EventBus eventBus;
  private final PlatformService platformService;
  private final LibraryService libraryService;
  /** Held strongly; the service only keeps a weak reference to it. */
  private javafx.beans.value.ChangeListener<LibrarySnapshot> librarySnapshotListener;
  private final LibraryPrompts libraryPrompts;
  /** Section header entries ("Open Annihilation Library") in the mod list: shown, never selectable. */
  private final java.util.Set<FeaturedMod> libraryHeaders = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
  private final LibraryMapPreviewService libraryMapPreviewService;
  /** The installed Library mods offered below the featured mods, each as a pseudo featured mod "oalibrary". */
  private final Map<FeaturedMod, LibraryMod> libraryEntries = new java.util.IdentityHashMap<>();
  /** The selectable stand-in shown when OA is ready but offers no Library mods; never hostable. */
  private FeaturedMod libraryPlaceholder;
  /** Shown names of the selected Library mod maps, by key (name@pack for pack maps). */
  private final Map<String, String> libraryMapShownNames = new HashMap<>();

  public Label mapSizeLabel;
  public Label mapPlayersLabel;
  public Label mapWindLabel;
  public Label mapTidalLabel;
  public Label mapDescriptionLabel;
  public TextField mapSearchTextField;
  public TextField titleTextField;
  public TextField passwordTextField;
  public TextField minRankingTextField;
  public TextField maxRankingTextField;
  public CheckBox enforceRankingCheckBox;
  public ListView<FeaturedMod> featuredModListView;
  public VBox libraryNoticeBox;
  public Label libraryNoticeLabel;
  public ListView<MapBean> mapListView;
  public StackPane createGameRoot;
  public Button createGameButton;
  public Button updateGameButton;
  public Button installGameButton;
  /** Set when the button under the list has nothing useful to do for the selected entry. */
  private final javafx.beans.property.BooleanProperty installBlocked = new javafx.beans.property.SimpleBooleanProperty();
  public VBox mapPreview;
  public Pane mapPreviewPane;
  public Pane mapPreviewOverlayPane;
  public Label versionLabel;
  public Label mapNameLabel;
  public Label hpiArchiveLabel;
  public ComboBox<PreviewType> mapPreviewTypeComboBox;
  public ComboBox<PreviewOverlayType> mapPreviewOverlayComboBox;
  public ComboBox<Integer> mapPreviewPlayersComboBox;
  public ComboBox<Integer> maxPlayersComboBox;
  public CheckBox onlyForFriendsCheckBox;
  public CheckBox reservedSlotsCheckBox;
  public Button manageReservedSlotsButton;
  public Label reservedSlotsSummaryLabel;
  public ComboBox<LiveReplayOption> liveReplayOptionComboBox;
  public ListView<MatchmakingQueue> mapPoolListView;

  public HBox rankedEnabledContainer;
  public CheckBox rankedEnabledCheckBox;
  public Label rankedEnabledLabel;
  public Button openGameFolderButton;
  public Button randomMapButton;
  @VisibleForTesting
  FilteredList<MapBean> filteredMapBeans;
  private Runnable onCloseButtonClickedListener;
  private boolean suppressTitlePersistence = false;

  private BooleanProperty validatedButtonsDisableProperty;
  private BooleanProperty modVersionUpdateCompletedProperty;
  private StringProperty interactionLevelProperty; // "CREATE", "UPDATE", "BROWSE"
  private BooleanProperty loadingMapsProperty;
  private BooleanProperty rankedMapPoolsAvailableProperty;
  private ObjectProperty<SelectGalacticWarMapEvent> selectGalacticWarMapEvent;

  private ObjectProperty<Game> contextGameProperty; // is player actually creating a new game (contextGame==null), or inspecting settings for an existing game?

  /**
   * Working set of player ids selected for the reserved-slots list. Edited
   * via the popup launched by {@link #onManageReservedSlotsClicked()} and
   * persisted to {@link LastGamePrefs} on host. The host is NOT in this
   * list — the server adds them implicitly.
   *
   * {@code reservedPlayerLoginsById} is a parallel cache of id -> login for
   * the same selection: persisted to {@link LastGamePrefs} alongside the ids
   * and fed back to the editor's display-login fallback so offline players
   * show their login rather than {@code #42}.
   */
  private final List<Integer> reservedPlayerIds = new ArrayList<>();
  private final Map<Integer, String> reservedPlayerLoginsById = new HashMap<>();
  /** Set while {@link #mirrorReservedSlotsFromContextGame} is seeding the
   *  checkbox / list from external state, so the change listener below
   *  doesn't write that state straight back to CREATE-mode prefs. */
  private boolean loadingReservedSlots = false;

  void setSelectingGalacticWarMap(SelectGalacticWarMapEvent selecting) {
    selectGalacticWarMapEvent.set(selecting);
  }

  void setContextGame(Game game) {
    if (game != null) {
      if (preferencesService.isGameExeValid(game.getFeaturedMod())) {
        this.featuredModListView.getItems().stream()
            .filter(mod -> mod.getTechnicalName().equals(game.getFeaturedMod()))
            .findAny()
            .ifPresent(mod -> this.featuredModListView.getSelectionModel().select(mod));
      }
      if (this.featuredModListView.getSelectionModel().getSelectedItem() != null) {
        mapService.optionalEnsureMap(this.featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName(), game.getMapName(), game.getMapCrc(), game.getMapArchiveName(), null, null);
      }
    }
    this.contextGameProperty.set(game);
    mirrorReservedSlotsFromContextGame(game);
    selectAppropriateMap();
  }

  /**
   * Mirror the reserved-slots state from the context game (UPDATE mode) into
   * the dialog. When {@code game} is null (CREATE mode) we instead reload
   * from {@link LastGamePrefs} so reopening the dialog after editing an
   * existing game gets you back to your saved CREATE-time selection.
   *
   * Suppresses the prefs-persistence listener via {@code loadingReservedSlots}
   * so seeding the checkbox doesn't accidentally clobber the user's CREATE
   * prefs with the in-game state.
   */
  private void mirrorReservedSlotsFromContextGame(Game game) {
    loadingReservedSlots = true;
    try {
      reservedPlayerIds.clear();
      reservedPlayerLoginsById.clear();
      if (game == null) {
        // CREATE mode — reload from prefs.
        LastGamePrefs lastGame = preferencesService.getPreferences().getLastGame();
        reservedSlotsCheckBox.setSelected(lastGame.isLastReservedSlotsEnabled());
        reservedPlayerIds.addAll(lastGame.getLastReservedPlayerIds());
        List<Integer> ids = lastGame.getLastReservedPlayerIds();
        List<String> logins = lastGame.getLastReservedPlayerLogins();
        int n = Math.min(ids.size(), logins.size());
        for (int i = 0; i < n; i++) {
          if (ids.get(i) != null && logins.get(i) != null) {
            reservedPlayerLoginsById.put(ids.get(i), logins.get(i));
          }
        }
      } else {
        // UPDATE mode — mirror from the live game's broadcast state.
        reservedSlotsCheckBox.setSelected(game.isReservedSlotsEnabled());
        String hostLogin = game.getHost();
        List<Integer> ids = game.getReservedPlayerIds();
        List<String> logins = game.getReservedPlayers();
        int n = Math.min(ids.size(), logins.size());
        for (int i = 0; i < n; i++) {
          Integer pid = ids.get(i);
          String login = logins.get(i);
          if (pid == null) continue;
          // Skip the host — server keeps them implicitly and our local list excludes them.
          if (login != null && login.equals(hostLogin)) continue;
          reservedPlayerIds.add(pid);
          if (login != null) {
            reservedPlayerLoginsById.put(pid, login);
          }
        }
      }
    } finally {
      loadingReservedSlots = false;
    }
    updateReservedSlotsSummary();
  }

  String getInteractionLevel() {
    if (interactionLevelProperty.get() == null) {
      return "CREATE";
    }
    else {
      return interactionLevelProperty.get();
    }
  }

  StringProperty getInteractionLevelProperty() {
    return interactionLevelProperty;
  }

  static final private ConcurrentHashMap<String, Pattern> mapFilterRegexPatterns = new ConcurrentHashMap<>();
  private void setFilteredMapBeansPredicate(String filter) {

    if (filter.isEmpty()) {
      filteredMapBeans.setPredicate(null);

    } else if (filter.startsWith("regex:")) {
      final List<Pattern> patterns = new ArrayList<>();
      for (String part : filter.substring(6).split(";")) {
        if (part.isEmpty()) {
          continue;
        }
        try {
          mapFilterRegexPatterns.computeIfAbsent(part, Pattern::compile);
        }
        catch (PatternSyntaxException e) {
          continue;
        }
        patterns.add(mapFilterRegexPatterns.get(part));
      }
      if (patterns.isEmpty()) {
        filteredMapBeans.setPredicate(null);
      }
      else {
        filteredMapBeans.setPredicate(mapInfoBean ->
            patterns.stream()
                .anyMatch(p -> p.matcher(mapInfoBean.getMapName()).find())
        );
      }

    } else {
      filteredMapBeans.setPredicate(mapInfoBean -> mapInfoBean.getMapName().toLowerCase().contains(filter.toLowerCase()));
    }

    if (!filteredMapBeans.isEmpty() && mapListView.getSelectionModel().getSelectedItem() == null) {
      mapListView.getSelectionModel().select(0);
    }
  }

  public void initialize() {
    validatedButtonsDisableProperty = new SimpleBooleanProperty();
    modVersionUpdateCompletedProperty = new SimpleBooleanProperty(false);
    interactionLevelProperty = new SimpleStringProperty();
    contextGameProperty = new SimpleObjectProperty<>();
    loadingMapsProperty = new SimpleBooleanProperty();
    rankedMapPoolsAvailableProperty = new SimpleBooleanProperty();
    selectGalacticWarMapEvent = new SimpleObjectProperty<>();

    JavaFxUtil.addLabelContextMenus(uiService, mapNameLabel, hpiArchiveLabel, mapDescriptionLabel);
    versionLabel.managedProperty().bind(versionLabel.visibleProperty());
    mapNameLabel.managedProperty().bind(mapNameLabel.visibleProperty());
    hpiArchiveLabel.managedProperty().bind(hpiArchiveLabel.visibleProperty());
    mapWindLabel.managedProperty().bind(mapWindLabel.visibleProperty());
    mapTidalLabel.managedProperty().bind(mapTidalLabel.visibleProperty());

    liveReplayOptionComboBox.getItems().setAll(LiveReplayOption.values());
    LiveReplayOption lastGameLiveReplayOption = preferencesService.getPreferences().getLastGame().getLastGameLiveReplayOption();
    liveReplayOptionComboBox.getSelectionModel().select(
        lastGameLiveReplayOption == LiveReplayOption.DISABLED
          ? LiveReplayOption.FIVE_MINUTES
          : lastGameLiveReplayOption);
    liveReplayOptionComboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(LiveReplayOption replayOption) {
        return replayOption == null ? "null" : i18n.get(replayOption.getI18nKey());
      }
      @Override
      public LiveReplayOption fromString(String string) {
        throw new UnsupportedOperationException("Not supported");
      }
    });
    configureShortComboBoxPopup(liveReplayOptionComboBox);

    mapPreviewTypeComboBox.getItems().setAll(PreviewType.values());
    mapPreviewTypeComboBox.getSelectionModel().select(0);
    mapPreviewTypeComboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(PreviewType previewType) {
        return previewType == null ? "null" : i18n.get(previewType.getI18nKey());
      }
      @Override
      public PreviewType fromString(String string) {
        throw new UnsupportedOperationException("Not supported");
      }
    });
    configureShortComboBoxPopup(mapPreviewTypeComboBox);
    mapPreviewTypeComboBox.getSelectionModel().selectedItemProperty().addListener(
        (observable, oldValue, newValue) -> setSelectedMap(mapListView.getSelectionModel().getSelectedItem(), newValue,
            mapPreviewOverlayComboBox.getSelectionModel().getSelectedItem(), getPreviewPlayers()));

    mapPreviewOverlayComboBox.getItems().setAll(PreviewOverlayType.values());
    mapPreviewOverlayComboBox.getSelectionModel().select(PreviewOverlayType.NONE);
    mapPreviewOverlayComboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(PreviewOverlayType previewOverlayType) {
        return previewOverlayType == null ? "null" : i18n.get(previewOverlayType.getI18nKey());
      }
      @Override
      public PreviewOverlayType fromString(String string) {
        throw new UnsupportedOperationException("Not supported");
      }
    });
    configureShortComboBoxPopup(mapPreviewOverlayComboBox);
    mapPreviewOverlayComboBox.getSelectionModel().selectedItemProperty().addListener(
        (observable, oldValue, newValue) -> setSelectedMap(mapListView.getSelectionModel().getSelectedItem(),
            mapPreviewTypeComboBox.getSelectionModel().getSelectedItem(), newValue, getPreviewPlayers()));

    maxPlayersComboBox.getItems().setAll(getPlayerCountOptions());

    maxPlayersComboBox.getSelectionModel().select(Integer.valueOf(preferencesService.getPreferences().getLastGame().getMaxPlayers()));
    maxPlayersComboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(Integer maxPlayers) {
        return String.valueOf(maxPlayers);
      }
      @Override
      public Integer fromString(String string) {
        throw new UnsupportedOperationException("Not supported");
      }
    });
    configureShortComboBoxPopup(maxPlayersComboBox);

    mapPreviewPlayersComboBox.getItems().setAll(getPlayerCountOptions());
    mapPreviewPlayersComboBox.getSelectionModel().select(Integer.valueOf(2));
    mapPreviewPlayersComboBox.setConverter(new StringConverter<>() {
      @Override
      public String toString(Integer players) {
        return String.valueOf(players);
      }
      @Override
      public Integer fromString(String string) {
        throw new UnsupportedOperationException("Not supported");
      }
    });
    configureShortComboBoxPopup(mapPreviewPlayersComboBox);
    mapPreviewPlayersComboBox.getSelectionModel().selectedItemProperty().addListener(
        (observable, oldValue, newValue) -> setSelectedMap(mapListView.getSelectionModel().getSelectedItem(),
            mapPreviewTypeComboBox.getSelectionModel().getSelectedItem(), mapPreviewOverlayComboBox.getSelectionModel().getSelectedItem(), getPreviewPlayers()));

    mapSearchTextField.textProperty().addListener(
        (observable, oldValue, newValue) -> setFilteredMapBeansPredicate(newValue));
    mapSearchTextField.setOnKeyPressed(event -> {
      MultipleSelectionModel<MapBean> selectionModel = mapListView.getSelectionModel();
      int currentMapIndex = selectionModel.getSelectedIndex();
      int newMapIndex = currentMapIndex;
      if (KeyCode.DOWN == event.getCode()) {
        if (filteredMapBeans.size() > currentMapIndex + 1) {
          newMapIndex++;
        }
        event.consume();
      } else if (KeyCode.UP == event.getCode()) {
        if (currentMapIndex > 0) {
          newMapIndex--;
        }
        event.consume();
      }
      selectionModel.select(newMapIndex);
      mapListView.scrollTo(newMapIndex);
    });

    JavaFxUtil.makeNumericTextField(minRankingTextField, MAX_RATING_LENGTH, true);
    JavaFxUtil.makeNumericTextField(maxRankingTextField, MAX_RATING_LENGTH, true);

    LastGamePrefs lastGame = preferencesService.getPreferences().getLastGame();
    reservedSlotsCheckBox.setSelected(lastGame.isLastReservedSlotsEnabled());
    reservedPlayerIds.addAll(lastGame.getLastReservedPlayerIds());
    // Rehydrate the id -> login fallback map from the parallel logins list.
    // Tolerate length mismatches just in case prefs were written by an older
    // version without the parallel array.
    List<Integer> persistedIds = lastGame.getLastReservedPlayerIds();
    List<String> persistedLogins = lastGame.getLastReservedPlayerLogins();
    int n = Math.min(persistedIds.size(), persistedLogins.size());
    for (int i = 0; i < n; i++) {
      if (persistedIds.get(i) != null && persistedLogins.get(i) != null) {
        reservedPlayerLoginsById.put(persistedIds.get(i), persistedLogins.get(i));
      }
    }
    // manageReservedSlotsButton.disableProperty bound in init() once the
    // interaction-level property is available; it also factors in the
    // checkbox's selected state and its own disable state.
    reservedSlotsSummaryLabel.visibleProperty().bind(reservedSlotsCheckBox.selectedProperty());
    reservedSlotsSummaryLabel.managedProperty().bind(reservedSlotsSummaryLabel.visibleProperty());
    reservedSlotsCheckBox.selectedProperty().addListener((obs, was, isNow) -> {
      updateReservedSlotsSummary();
      // Persist only in CREATE mode — UPDATE mode is editing a live game and
      // should leave CREATE-time prefs untouched. Also skip while we're
      // mid-mirror from a context game.
      if (loadingReservedSlots) return;
      if (!"CREATE".equals(getInteractionLevel())) return;
      lastGame.setLastReservedSlotsEnabled(isNow);
      preferencesService.storeInBackground();
    });
    updateReservedSlotsSummary();

    init();
    modVersionUpdateCompletedProperty.set(true);
  }

  private void updateReservedSlotsSummary() {
    int count = reservedPlayerIds.size();
    if (count == 0) {
      reservedSlotsSummaryLabel.setText(i18n.get("reservedSlots.summary.empty"));
    } else {
      reservedSlotsSummaryLabel.setText(i18n.get("reservedSlots.summary.count", count));
    }
  }

  public void onManageReservedSlotsClicked() {
    ReservedPlayersEditorController editor = uiService.loadFxml("theme/play/reserved_players_editor.fxml");
    Integer max = maxPlayersComboBox.getValue();
    if (max != null) {
      editor.maxPlayersProperty().set(max);
    }
    editor.setReservedPlayerIds(reservedPlayerIds);
    // Seed the editor's display-login fallback so offline reserved players
    // appear as their saved login rather than "#42".
    editor.setDisplayLogins(reservedPlayerLoginsById);
    // The host (current player) will be implicitly reserved by the server,
    // but the editor pins them at top of the list and counts them toward
    // the cap so the displayed N/max matches what the user will see in
    // the game-detail view after host.
    playerService.getCurrentPlayer().ifPresent(p ->
        editor.setHost(p.getId(), p.getUsername()));

    FxStage fxStage = FxStage.create(editor.getRoot())
        .initOwner(createGameRoot.getScene() != null ? createGameRoot.getScene().getWindow() : null)
        .initModality(Modality.WINDOW_MODAL)
        .withSceneFactory(uiService::createScene)
        .allowMinimize(false)
        .apply();
    Stage popup = fxStage.getStage();
    popup.setTitle(i18n.get("reservedSlots.editor.title"));
    popup.setOnHidden(e -> {
      // Strip the host id when persisting — host changes (re-login as a
      // different account) shouldn't leave a stale id in prefs that ends up
      // as a regular reserved entry next session.
      Integer editorHostId = editor.getHostId();
      Map<Integer, String> editorLogins = editor.getDisplayLogins();
      List<Integer> nonHostIds = new ArrayList<>();
      List<String> nonHostLogins = new ArrayList<>();
      for (Integer id : editor.getReservedPlayerIds()) {
        if (editorHostId != null && editorHostId.equals(id)) continue;
        nonHostIds.add(id);
        // Prefer the editor's snapshot, fall back to a live PlayerService
        // lookup, fall back to a blank string (still parallel — the list
        // lengths must match so the read-side index alignment holds).
        String login = editorLogins.get(id);
        if (login == null) {
          login = playerService.getPlayerById(id).map(Player::getUsername).orElse("");
        }
        nonHostLogins.add(login);
      }
      reservedPlayerIds.clear();
      reservedPlayerIds.addAll(nonHostIds);
      reservedPlayerLoginsById.clear();
      for (int i = 0; i < nonHostIds.size(); i++) {
        String login = nonHostLogins.get(i);
        if (login != null && !login.isEmpty()) {
          reservedPlayerLoginsById.put(nonHostIds.get(i), login);
        }
      }
      // Persist to prefs only in CREATE mode. In UPDATE mode the live game
      // gets the new list immediately so the host doesn't have to click
      // Update for a manage-list change to take effect.
      if ("UPDATE".equals(getInteractionLevel())) {
        gameService.sendReservedPlayers(new ArrayList<>(reservedPlayerIds));
      } else {
        LastGamePrefs prefs = preferencesService.getPreferences().getLastGame();
        prefs.setLastReservedPlayerIds(reservedPlayerIds);
        prefs.setLastReservedPlayerLogins(nonHostLogins);
        preferencesService.storeInBackground();
      }
      updateReservedSlotsSummary();
    });
    popup.show();
  }

  public Optional<MapBean> getCurrentSelectedMap() {
    return Optional.ofNullable(mapListView.getSelectionModel().getSelectedItem());
  }

  public void onCloseButtonClicked() {
    selectGalacticWarMapEvent.set(null);
    onCloseButtonClickedListener.run();
  }

  private StringBinding createValidatedButtonTextBinding(String nominalText) {
    return Bindings.createStringBinding(() -> {
      switch (fafService.connectionStateProperty().get()) {
        case DISCONNECTED:
          return i18n.get("game.create.disconnected");
        case CONNECTING:
          return i18n.get("game.create.connecting");
        default:
          break;
      }
      if (Strings.isNullOrEmpty(titleTextField.getText())) {
        return i18n.get("game.create.titleMissing");
      } else if (!validateTitle(titleTextField.getText())) {
        return i18n.get("game.create.titleIllegal");
      } else if (featuredModListView.getSelectionModel().getSelectedItem() == null) {
        return i18n.get("game.create.featuredModMissing");
      } else if (isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem())) {
        return i18n.get("game.create.libraryNoneSelected");
      } else if (mapListView.getSelectionModel().getSelectedItem() == null) {
        return i18n.get("game.create.mapMissing");
      }
      return nominalText;
    }, titleTextField.textProperty(), featuredModListView.getSelectionModel().selectedItemProperty(),
        fafService.connectionStateProperty(), mapListView.getSelectionModel().selectedItemProperty());
  }

  String calcInteractionLevel() {
    final String currentPlayer = playerService.getCurrentPlayer().isPresent()
        ? playerService.getCurrentPlayer().get().getUsername()
        : "";

    final boolean isCurrentGameSameAsContextGame = contextGameProperty.get() != null &&
            gameService.getCurrentGame() != null &&
            contextGameProperty.get().getId() == gameService.getCurrentGame().getId();

    final boolean isPlayerHost = gameService.getCurrentGame() != null &&
            gameService.getCurrentGame().getHost().equals(currentPlayer);

    boolean isGameStaging = gameService.getCurrentGame() != null &&
            gameService.getCurrentGame().getStatus() == GameStatus.STAGING;

    final boolean isCurrentGameGalacticWar = gameService.getCurrentGame() != null &&
            gameService.getCurrentGame().getGalacticWarPlanetName() != null;

    if (selectGalacticWarMapEvent.get() != null) {
      return "SELECT_MAP_GW";
    }

    if (gameService.getCurrentGame() == null || playerService.getCurrentPlayer().isEmpty() || contextGameProperty.get() == null) {
      if (!isCurrentGameGalacticWar) {
        return "CREATE";
      }
    }

    if (isCurrentGameSameAsContextGame && isPlayerHost && isGameStaging) {
      if (isCurrentGameGalacticWar) {
        setFriendsOnly(false);
        setPassword("");
        return "UPDATE_GW";
      } else {
        return "UPDATE";
      }
    }
    else {
      return "BROWSE";
    }
  }

  private void init() {
    bindGameVisibility();
    bindLiveReplayDelayOption();
    bindMaxPlayersOption();
    initMapSelection(KnownFeaturedMod.DEFAULT.getBaseGameName());
    initFeaturedModList();
    initMapPoolList();
    initRatingBoundaries();
    setGameTitle();
    initPassword();

    titleTextField.textProperty().addListener((observable, oldValue, newValue) -> {
      validateTitle(newValue);
      if (!getInteractionLevel().equals("UPDATE_GW") && !suppressTitlePersistence) {
        preferencesService.getPreferences().getLastGame().setLastGameTitle(newValue);
        preferencesService.storeInBackground();
      }
    });

    createGameButton.textProperty().bind(createValidatedButtonTextBinding(i18n.get("game.create.create")));
    updateGameButton.textProperty().bind(createValidatedButtonTextBinding(i18n.get("game.create.update")));

    validatedButtonsDisableProperty.bind(
        Bindings.createBooleanBinding(() -> !validateTitle(titleTextField.getText()), titleTextField.textProperty())
            .or(featuredModListView.getSelectionModel().selectedItemProperty().isNull())
            .or(fafService.connectionStateProperty().isNotEqualTo(CONNECTED))
            .or(mapListView.getSelectionModel().selectedItemProperty().isNull())
            .or(modVersionUpdateCompletedProperty.not())
            .or(Bindings.createBooleanBinding(
                () -> isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem()),
                featuredModListView.getSelectionModel().selectedItemProperty()))
            // Library mods have no map pool (they list OA's maps and are always unrated), so none is selected
            .or(Bindings.createBooleanBinding(
                () -> mapPoolListView.getSelectionModel().getSelectedItem() == null
                    && !libraryEntries.containsKey(featuredModListView.getSelectionModel().getSelectedItem()),
                mapPoolListView.getSelectionModel().selectedItemProperty(),
                featuredModListView.getSelectionModel().selectedItemProperty()))
    );
    interactionLevelProperty.bind(Bindings.createStringBinding(
        this::calcInteractionLevel, gameService.getCurrentGameStatusProperty(), contextGameProperty, selectGalacticWarMapEvent));

    createGameButton.disableProperty().bind(validatedButtonsDisableProperty);
    updateGameButton.disableProperty().bind(interactionLevelProperty.isEqualTo("BROWSE"));
    mapPoolListView.disableProperty().bind(interactionLevelProperty.isEqualTo("BROWSE")
        .or(interactionLevelProperty.isEqualTo("UPDATE_GW")));
    liveReplayOptionComboBox.disableProperty().bind(interactionLevelProperty.isEqualTo("BROWSE")
        .or(interactionLevelProperty.isEqualTo("SELECT_MAP_GW")));
    passwordTextField.disableProperty().bind(interactionLevelProperty.isEqualTo("BROWSE")
        .or(interactionLevelProperty.isEqualTo("SELECT_MAP_GW")
            .or(interactionLevelProperty.isEqualTo("UPDATE_GW"))));
    mapListView.disableProperty().bind(interactionLevelProperty.isEqualTo("BROWSE")
            .or(interactionLevelProperty.isEqualTo("UPDATE_GW")).or(loadingMapsProperty));
    randomMapButton.disableProperty().bind(mapListView.disabledProperty());
    mapSearchTextField.disableProperty().bind(mapListView.disabledProperty());

    rankedEnabledCheckBox.setSelected(true);
    rankedEnabledCheckBox.disableProperty().bind(
        interactionLevelProperty.isEqualTo("BROWSE")
            .or(interactionLevelProperty.isEqualTo("UPDATE_GW"))
            .or(interactionLevelProperty.isEqualTo("SELECT_MAP_GW"))
            .or(rankedMapPoolsAvailableProperty.not()));
    rankedEnabledLabel.disableProperty().bind(rankedEnabledCheckBox.disabledProperty());

    createGameButton.visibleProperty().bind(interactionLevelProperty.isEqualTo("CREATE"));
    updateGameButton.visibleProperty().bind(createGameButton.visibleProperty().not());
    titleTextField.disableProperty().bind(updateGameButton.visibleProperty());
    onlyForFriendsCheckBox.disableProperty().bind(updateGameButton.visibleProperty());
    featuredModListView.disableProperty().bind(updateGameButton.visibleProperty());
    installGameButton.disableProperty().bind(updateGameButton.visibleProperty().or(installBlocked));
    openGameFolderButton.disableProperty().bind(updateGameButton.visibleProperty());

    // Reserved-slots controls are editable only in CREATE and UPDATE modes —
    // disabled in BROWSE (read-only inspection of someone else's game),
    // UPDATE_GW (galactic war games don't support reserved slots), and
    // SELECT_MAP_GW (transient GW map-selection dialog).
    reservedSlotsCheckBox.disableProperty().bind(
        interactionLevelProperty.isEqualTo("BROWSE")
            .or(interactionLevelProperty.isEqualTo("UPDATE_GW"))
            .or(interactionLevelProperty.isEqualTo("SELECT_MAP_GW")));
    manageReservedSlotsButton.disableProperty().bind(
        reservedSlotsCheckBox.selectedProperty().not()
            .or(reservedSlotsCheckBox.disabledProperty()));
  }

  public void sever() {
    createGameButton.textProperty().unbind();
    updateGameButton.textProperty().unbind();
    validatedButtonsDisableProperty.unbind();
    interactionLevelProperty.unbind();
    onlyForFriendsCheckBox.selectedProperty().unbind();
    enforceRankingCheckBox.selectedProperty().unbind();
  }

  private boolean validateTitle(String gameTitle) {
    boolean invalid = Strings.isNullOrEmpty(gameTitle) ||
        gameTitle.toLowerCase().contains("galactic war") &&
            !getInteractionLevel().equals("UPDATE_GW");
    titleTextField.pseudoClassStateChanged(PSEUDO_CLASS_INVALID, invalid);
    return !invalid;
  }

  private void initPassword() {
    LastGamePrefs lastGamePrefs = preferencesService.getPreferences().getLastGame();
    passwordTextField.setText(lastGamePrefs.getLastGamePassword());
    JavaFxUtil.addListener(passwordTextField.textProperty(), (observable, oldValue, newValue) -> {
      lastGamePrefs.setLastGamePassword(newValue);
      preferencesService.storeInBackground();
    });
  }

  private void bindGameVisibility() {
    onlyForFriendsCheckBox.selectedProperty().bindBidirectional(
        preferencesService.getPreferences()
            .getLastGame()
            .lastGameOnlyFriendsProperty()
    );
    onlyForFriendsCheckBox.selectedProperty().addListener(observable -> preferencesService.storeInBackground());
  }

  private void bindLiveReplayDelayOption() {
    liveReplayOptionComboBox.getSelectionModel().selectedItemProperty().addListener((obs,oldValue,newValue) -> {
      preferencesService.getPreferences().getLastGame().setLastGameLiveReplayOption(newValue);
      preferencesService.storeInBackground();
    });
  }

  private void bindMaxPlayersOption() {
    maxPlayersComboBox.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, newValue) -> {
      preferencesService.getPreferences().getLastGame().setMaxPlayers(newValue);
      preferencesService.storeInBackground();
    });
  }

  private List<Integer> getPlayerCountOptions() {
    return IntStream.rangeClosed(2, 10)
        .map(i -> 12 - i) // Maps (2 -> 10), (3 -> 9), ..., (10 -> 2)
        .boxed()
        .collect(Collectors.toList());
  }

  private <T> void configureShortComboBoxPopup(ComboBox<T> comboBox) {
    int visibleRows = comboBox.getItems().size();
    double popupHeight = visibleRows * SHORT_COMBO_BOX_POPUP_CELL_HEIGHT + SHORT_COMBO_BOX_POPUP_EXTRA_HEIGHT;
    comboBox.setVisibleRowCount(visibleRows);
    comboBox.setCellFactory(listView -> {
      listView.setFixedCellSize(SHORT_COMBO_BOX_POPUP_CELL_HEIGHT);
      listView.setMinHeight(popupHeight);
      listView.setPrefHeight(popupHeight);
      listView.setMaxHeight(popupHeight);
      listView.minWidthProperty().bind(comboBox.widthProperty());
      listView.prefWidthProperty().bind(comboBox.widthProperty());
      listView.maxWidthProperty().bind(comboBox.widthProperty());
      return new ListCell<>() {
        @Override
        protected void updateItem(T item, boolean empty) {
          super.updateItem(item, empty);
          StringConverter<T> converter = comboBox.getConverter();
          setText(empty || item == null ? null : converter == null ? String.valueOf(item) : converter.toString(item));
        }
      };
    });
  }

  private int getPreviewPlayers() {
    Integer previewPlayers = mapPreviewPlayersComboBox.getSelectionModel().getSelectedItem();
    if (previewPlayers != null) {
      return previewPlayers;
    }

    Integer maxPlayers = maxPlayersComboBox.getSelectionModel().getSelectedItem();
    return maxPlayers != null ? maxPlayers : 10;
  }

  protected void initMapSelection(String modTechnical) {
    setAvailableMaps(modTechnical);
    mapListView.setCellFactory(param -> new StringListCell<>(
        mapBean -> libraryMapShownNames.getOrDefault(mapBean.getMapName(), mapBean.getMapName())));
    ChangeListener<MapBean> selectedMapChangeListener = (observable, oldValue, newValue) -> JavaFxUtil.runLater(() -> {
      PreviewType previewType = mapPreviewTypeComboBox.getSelectionModel().getSelectedItem();
      PreviewOverlayType previewOverlayType = mapPreviewOverlayComboBox.getSelectionModel().getSelectedItem();
      setSelectedMap(newValue, previewType, previewOverlayType, getPreviewPlayers());
    });
    mapListView.getSelectionModel().selectedItemProperty().addListener(selectedMapChangeListener);
    selectedMapChangeListener.changed(null, null, mapListView.getSelectionModel().selectedItemProperty().getValue());
  }

  final Map<String, FilteredList<MapBean> > filteredMapBeansByMod = new HashMap<>();
  final Map<String, FilteredList<MapBean> > filteredMapBeansByQueue = new HashMap<>();
  protected void setAvailableMaps(String modTechnical) {
    if (isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem())) {
      libraryMapShownNames.clear();
      loadingMapsProperty.set(false);
      doSetAvailableMaps(modTechnical, new FilteredList<>(FXCollections.observableArrayList()));
      return;
    }
    if (LibraryGameInfo.isLibraryMod(modTechnical)) {
      setAvailableLibraryMaps();
      return;
    }
    libraryMapShownNames.clear();
    if (rankedEnabledCheckBox.isSelected() && mapPoolListView.getSelectionModel().getSelectedItem() != null &&
        !mapService.getInstalledMaps(modTechnical).isEmpty()) {
      MatchmakingQueue selectedQueue = mapPoolListView.getSelectionModel().getSelectedItem();
      if (rankedEnabledCheckBox.isSelected() && selectedQueue != null && !mapService.getInstalledMaps(modTechnical).isEmpty()) {
        if (filteredMapBeansByQueue.containsKey(selectedQueue.getQueueName())) {
          doSetAvailableMaps(modTechnical, filteredMapBeansByQueue.get(selectedQueue.getQueueName()));
        } else {
          loadingMapsProperty.set(true);
          if (selectedQueue.getQueueName().equals(ALL_MAPS_PSUEDO_QUEUE_NAME_KEY)) {
            mapService.getAllRankedMaps().thenAccept(mapList -> {
              FilteredList<MapBean> fl = new FilteredList<>(FXCollections.observableArrayList(mapList)
                  .sorted((o1, o2) -> o1.getMapName().compareToIgnoreCase(o2.getMapName())));
              filteredMapBeansByQueue.put(selectedQueue.getQueueName(), fl);
              doSetAvailableMaps(modTechnical, fl);
              loadingMapsProperty.set(false);
            });
          } else {
            fafService.getMatchmakerQueueMapPools().thenAccept(allQueues -> {
              allQueues.stream()
                  .filter(_q -> _q.getQueueId() == selectedQueue.getQueueId())
                  .findFirst()
                  .ifPresent(q -> {
                    FilteredList<MapBean> fl = new FilteredList<>(FXCollections.observableArrayList(q.getMapPool())
                        .sorted((o1, o2) -> o1.getMapName().compareToIgnoreCase(o2.getMapName())));
                    filteredMapBeansByQueue.put(selectedQueue.getQueueName(), fl);
                    doSetAvailableMaps(modTechnical, fl);
                  });
              loadingMapsProperty.set(false);
            });
          }
        }
      }
    }
    else {
      if (!filteredMapBeansByMod.containsKey(modTechnical)) {
        filteredMapBeansByMod.put(
            modTechnical,
            new FilteredList<>(mapService.getInstalledMaps(modTechnical)
                .filtered(mapBean -> mapBean.getType() == Type.SKIRMISH)
                .sorted((o1, o2) -> o1.getMapName().compareToIgnoreCase(o2.getMapName())))
        );
      }
      doSetAvailableMaps(modTechnical, filteredMapBeansByMod.get(modTechnical));
    }
  }

  /** The maps OA has for the selected Library mod content (not the TAF map vault). */
  private void setAvailableLibraryMaps() {
    LibraryMod mod = libraryEntries.get(featuredModListView.getSelectionModel().getSelectedItem());
    if (mod == null) {
      return;
    }
    loadingMapsProperty.set(true);
    libraryService.mapsFor(mod).thenAccept(maps -> JavaFxUtil.runLater(() -> {
      libraryMapShownNames.clear();
      List<MapBean> beans = new ArrayList<>();
      for (ListedMap map : maps) {
        MapBean bean = new MapBean();
        bean.setMapName(map.key());
        bean.setType(MapBean.Type.SKIRMISH);
        bean.setPlayers(map.players());
        libraryMapShownNames.put(map.key(), map.shownName());
        beans.add(bean);
      }
      beans.sort((a, b) -> libraryMapShownNames.get(a.getMapName())
          .compareToIgnoreCase(libraryMapShownNames.get(b.getMapName())));
      FilteredList<MapBean> items = new FilteredList<>(FXCollections.observableArrayList(beans));
      filteredMapBeans = items;
      setFilteredMapBeansPredicate(mapSearchTextField.getText());
      mapListView.setItems(items);
      selectAppropriateMap();
      loadingMapsProperty.set(false);
    })).exceptionally(throwable -> {
      log.warn("Could not list the maps of {}", mod.id(), throwable);
      JavaFxUtil.runLater(() -> loadingMapsProperty.set(false));
      notificationService.addImmediateErrorNotification(throwable, "game.create.failed");
      return null;
    });
  }

  protected void doSetAvailableMaps(String modTechnical, FilteredList<MapBean> items) {
    JavaFxUtil.runLater(() -> {
      filteredMapBeans = items;
      setFilteredMapBeansPredicate(mapSearchTextField.getText());

      Path installedExePath = preferencesService.getTotalAnnihilation(modTechnical).getInstalledExePath();
      if (items.isEmpty() && installedExePath != null && Files.isExecutable(installedExePath)
          && !isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem())) {
        mapListView.setItems(mapService.getOfficialMaps());
      } else {
        mapListView.setItems(items);
      }
      selectAppropriateMap();
    });
  }

  protected void setAvailableMapPools(String modTechnical) {

    mapPoolListView.getItems().clear();
    fafService.getMatchmakerQueueMapPools()
        .thenAccept(queues -> {
          queues = queues.stream().filter(q -> q.getFeaturedMod().getTechnicalName().equals(modTechnical)).toList();
          Stream<MatchmakingQueue> queuesPlusGlobal = Stream.concat(
              Stream.of(MatchmakingQueue.makePsuedoQueue(
                  ALL_MAPS_PSUEDO_QUEUE_NAME_KEY,
                  featuredModListView.getSelectionModel().getSelectedItem(),
                  queues.isEmpty() ? DEFAULT_RATING_TYPE : queues.get(0).getLeaderboard().getTechnicalName())
              ),
              queues.stream()
          );

          queuesPlusGlobal
              .filter(q -> !q.getLeaderboard().getLeaderboardHidden())
              .map(q -> new javafx.util.Pair<>(q,
                  q.getLeaderboard().getNameKey().equals(ALL_MAPS_PSUEDO_QUEUE_NAME_KEY)
                      ? mapService.getAllRankedMaps()
                      : CompletableFuture.completedFuture(q.getMapPool())))
              .forEach(queueAndMapsPair -> queueAndMapsPair.getValue().thenAccept(maps -> JavaFxUtil.runLater(() -> {
                if (maps != null && !maps.isEmpty()
                    && featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName().equals(modTechnical)
                    && !mapPoolListView.getItems().stream()
                    .anyMatch(listItem -> listItem.getQueueId() == queueAndMapsPair.getKey().getQueueId())) {
                  if (queueAndMapsPair.getKey().getLeaderboard().getNameKey().equals(ALL_MAPS_PSUEDO_QUEUE_NAME_KEY)) {
                    mapPoolListView.getItems().add(0, queueAndMapsPair.getKey());
                    mapPoolListView.getSelectionModel().select(0);
                  }
                  else {
                    mapPoolListView.getItems().add(queueAndMapsPair.getKey());
                  }
                }
              })));
        });

    rankedMapPoolsAvailableProperty.bind(Bindings.isNotEmpty(mapPoolListView.getItems()));
  }

  protected void setSelectedMap(MapBean newValue, PreviewType previewType, PreviewOverlayType previewOverlayType, int maxNumPlayers) {
    JavaFxUtil.assertApplicationThread();

    if (newValue == null) {
      mapPreview.setVisible(false);
      setMapPreviewPaneBackground(mapPreviewPane, null);
      setMapPreviewPaneBackground(mapPreviewOverlayPane, null);
      return;
    }
    FeaturedMod selectedMod = featuredModListView.getSelectionModel().getSelectedItem();
    if (isLibraryPlaceholder(selectedMod)) {
      mapPreview.setVisible(false);
      setMapPreviewPaneBackground(mapPreviewOverlayPane, null);
      return;
    }
    if (selectedMod != null && LibraryGameInfo.isLibraryMod(selectedMod.getTechnicalName())) {
      setSelectedLibraryMap(libraryEntries.get(selectedMod), newValue,
          Optional.ofNullable(previewType).orElse(PreviewType.MINI),
          Optional.ofNullable(previewOverlayType).orElse(PreviewOverlayType.NONE), maxNumPlayers);
      return;
    }
    mapPreview.setVisible(true);
    previewType = Optional.ofNullable(previewType).orElse(PreviewType.MINI);
    previewOverlayType = Optional.ofNullable(previewOverlayType).orElse(PreviewOverlayType.NONE);

    preferencesService.getPreferences().getLastGame().setLastMap(newValue.getMapName());
    preferencesService.storeInBackground();

    String activeMod;
    if (featuredModListView.getSelectionModel().getSelectedItem() != null) {
      activeMod = featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName();
    }
    else {
      activeMod = preferencesService.getPreferences().getLastGame().getLastGameType();
    }
    MapBean mapDetails = mapService.getMapLocallyFromMapBean(activeMod, newValue).orElse(newValue);
    String previewMapName = mapDetails.getMapName();

    Image preview = mapService.loadPreview(activeMod, previewMapName, previewType, maxNumPlayers);
    setMapPreviewPaneBackground(mapPreviewPane, preview);
    Image previewOverlay = mapService.loadOverlayPreview(activeMod, previewMapName, previewOverlayType, maxNumPlayers);
    setMapPreviewPaneBackground(mapPreviewOverlayPane, previewOverlay);

    MapSize mapSize = mapDetails.getSize();
    mapSizeLabel.setText(i18n.get("mapPreview.size", mapSize.getWidthInKm(), mapSize.getHeightInKm()));
    setSignedMapStatLabel(mapWindLabel, formatWindSpeedRange(mapDetails.getWind()), "mapPreview.wind");
    setSignedMapStatLabel(mapTidalLabel, mapDetails.getTidal(), "mapPreview.tidal");
    mapPlayersLabel.setText(i18n.number(mapDetails.getPlayers()));
    mapDescriptionLabel.setText(formatMapDescription(mapDetails.getDescription()));

    setMapTitleLabels(mapDetails);

    ComparableVersion mapVersion = newValue.getVersion();
    if (mapVersion == null) {
      versionLabel.setVisible(false);
    } else {
      versionLabel.setText(i18n.get("map.versionFormat", mapVersion));
    }
  }

  /**
   * Shows a Library mod map. Its preview comes from {@link LibraryMapPreviewService} (maptool on the Library
   * folders, a TAF map of the same name, the registry's PNG), so it arrives later and may not exist, in which
   * case the pane stays empty. The vault knows nothing else about these maps beyond what OA listed.
   */
  private void setSelectedLibraryMap(LibraryMod mod, MapBean map, PreviewType previewType,
                                     PreviewOverlayType overlayType, int maxNumPlayers) {
    mapPreview.setVisible(true);
    setMapPreviewPaneBackground(mapPreviewPane, null);
    setMapPreviewPaneBackground(mapPreviewOverlayPane, null);
    preferencesService.getPreferences().getLastGame().setLastMap(map.getMapName());
    preferencesService.storeInBackground();

    mapSizeLabel.setText("");
    setSignedMapStatLabel(mapWindLabel, "", "mapPreview.wind");
    setSignedMapStatLabel(mapTidalLabel, "", "mapPreview.tidal");
    mapPlayersLabel.setText(i18n.number(map.getPlayers()));
    mapDescriptionLabel.setText("");
    versionLabel.setVisible(false);
    MapBean titled = new MapBean();
    titled.setMapName(libraryMapShownNames.getOrDefault(map.getMapName(), map.getMapName()));
    setMapTitleLabels(titled);

    if (mod == null) {
      return;
    }
    libraryMapPreviewService.loadPreview(mod.id(), mod.registry(), map.getMapName(), previewType)
        .thenAccept(image -> JavaFxUtil.runLater(() -> {
          if (isSelectedLibraryMap(map)) {
            setMapPreviewPaneBackground(mapPreviewPane, image.orElse(null));
          }
        }));
    // approximate: maptool reads the Library folders one layer at a time
    libraryMapPreviewService.loadOverlay(mod.id(), map.getMapName(), overlayType, maxNumPlayers)
        .thenAccept(image -> JavaFxUtil.runLater(() -> {
          if (isSelectedLibraryMap(map)) {
            setMapPreviewPaneBackground(mapPreviewOverlayPane, image.orElse(null));
          }
        }));
  }

  private boolean isSelectedLibraryMap(MapBean map) {
    MapBean current = mapListView.getSelectionModel().getSelectedItem();
    return current != null && current.getMapName().equals(map.getMapName());
  }

  private String formatMapDescription(String description) {
    return Optional.ofNullable(description)
        .map(Strings::emptyToNull)
        .map(FaStrings::removeLocalizationTag)
        .map(value -> value.replaceAll("\\s+", " ").trim())
        .orElseGet(() -> i18n.get("map.noDescriptionAvailable"));
  }

  private void setMapPreviewPaneBackground(Pane pane, Image image) {
    if (image == null) {
      pane.setBackground(null);
      return;
    }

    pane.setBackground(new Background(new BackgroundImage(image, NO_REPEAT, NO_REPEAT, CENTER,
        new BackgroundSize(BackgroundSize.AUTO, BackgroundSize.AUTO, false, false, true, false))));
  }

  private void setSignedMapStatLabel(Label label, String value, String i18nKey) {
    String displayValue = withPositiveSign(value);
    label.setVisible(!displayValue.isEmpty());
    if (!displayValue.isEmpty()) {
      label.setText(i18n.get(i18nKey, displayValue));
    }
  }

  private void setMapTitleLabels(MapBean map) {
    String archiveName = Strings.nullToEmpty(map.getHpiArchiveName()).trim();
    String mapName = Strings.nullToEmpty(map.getMapName()).trim();

    mapNameLabel.setText(mapName.isEmpty() ? archiveName : mapName);
    mapNameLabel.setVisible(!mapNameLabel.getText().isEmpty());
    hpiArchiveLabel.setText(archiveName);
    hpiArchiveLabel.setVisible(!archiveName.isEmpty() && !mapName.isEmpty());
  }

  private String formatWindSpeedRange(String value) {
    if (value == null || value.isBlank()) {
      return "";
    }

    String trimmed = value.trim();
    String[] parts = trimmed.split("-", 2);
    if (parts.length != 2) {
      return trimmed;
    }

    String minWind = formatWindSpeed(parts[0]);
    String maxWind = formatWindSpeed(parts[1]);
    if (minWind.isEmpty() || maxWind.isEmpty()) {
      return trimmed;
    }

    return minWind.equals(maxWind) ? minWind : minWind + "-" + maxWind;
  }

  private String formatWindSpeed(String value) {
    try {
      double wind = Double.parseDouble(value.trim().replace("+", "")) / WIND_SPEED_DISPLAY_SCALE;
      return Long.toString(Math.min(MAX_WIND_SPEED, Math.round(wind)));
    } catch (NumberFormatException e) {
      return "";
    }
  }

  private String withPositiveSign(String value) {
    if (value == null || value.isBlank()) {
      return "";
    }

    String trimmed = value.trim();
    if (trimmed.startsWith("+") || trimmed.startsWith("-")) {
      return trimmed;
    }
    return "+" + trimmed;
  }

  private void initFeaturedModList() {
    Function<FeaturedMod, String> isDefaultModString = mod ->
        Objects.equals(mod.getTechnicalName(), KnownFeaturedMod.DEFAULT.getTechnicalName()) ?
            " " + i18n.get("game.create.defaultGameTypeMarker") : null;

    Function<FeaturedMod, String> modMarker = mod -> libraryEntries.containsKey(mod)
        ? " [" + i18n.get("game.create.libraryBadge") + "]" : isDefaultModString.apply(mod);

    featuredModListView.setCellFactory(param ->
        new DualStringListCell<>(
            FeaturedMod::getDisplayName,
            modMarker,
            FeaturedMod::getDescription,
            STYLE_CLASS_DUAL_LIST_CELL, uiService
        ) {
          @Override
          protected void updateItem(FeaturedMod item, boolean empty) {
            super.updateItem(item, empty);
            setDisable(!empty && libraryHeaders.contains(item));
          }
        }
    );

    modService.getFeaturedMods().thenAccept(featuredModBeans -> JavaFxUtil.runLater(() -> {
      ObservableList<FeaturedMod> modSource = FXCollections.observableArrayList(featuredModBeans);
      featuredModListView.setItems(modSource.filtered(FeaturedMod::isVisible));
      offerLibraryMods(modSource);
      featuredModListView.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, newValue) -> {
        if (newValue != null && libraryHeaders.contains(newValue)) {
          // a section header: step over it in the direction of travel
          int headerIndex = featuredModListView.getItems().indexOf(newValue);
          int oldIndex = oldValue == null ? -1 : featuredModListView.getItems().indexOf(oldValue);
          JavaFxUtil.runLater(() -> featuredModListView.getSelectionModel().select(oldIndex > headerIndex ? headerIndex - 1 : headerIndex + 1));
        } else if (newValue != null) {
          JavaFxUtil.runLater(() -> setButtonStatesForFeaturedMod(newValue));
        }
      });
      selectLastOrDefaultGameType();
    }));
  }

  /**
   * Adds one entry per installed Library mod below the featured mods. Each entry is a pseudo featured mod
   * "oalibrary" named after the Library mod; picking one lists the OA maps for that mod and hosts an unrated OA game.
   */
  private void offerLibraryMods(ObservableList<FeaturedMod> modSource) {
    // the snapshot changes when OA is closed after its first-run setup, so render on every change, not once
    librarySnapshotListener = (observable, oldValue, newValue) -> {
      if (newValue != null) {
        JavaFxUtil.runLater(() -> renderLibrary(modSource, newValue));
      }
    };
    libraryService.snapshotProperty().addListener(new javafx.beans.value.WeakChangeListener<>(librarySnapshotListener));
    libraryService.refresh(true).exceptionally(throwable -> {
      log.info("Open Annihilation Library mods are not offered: {}", throwable.getMessage());
      return null;
    });
  }

  /**
   * Called each time the dialog is shown: this controller lives for the whole session, so the Library would
   * otherwise stay as it was at the first open. Never downloads (the first open already may).
   */
  public void recheckLibrary() {
    if (librarySnapshotListener != null) {
      libraryService.refresh(false).exceptionally(throwable -> {
        log.info("Open Annihilation Library re-check failed: {}", throwable.getMessage());
        return null;
      });
    }
  }

  /** Replaces the Library section (header and entries) and the notice with what the snapshot says, keeping the selection. */
  private void renderLibrary(ObservableList<FeaturedMod> modSource, LibrarySnapshot snapshot) {
    FeaturedMod selected = featuredModListView.getSelectionModel().getSelectedItem();
    LibraryMod selectedLibraryMod = libraryEntries.get(selected);
    boolean placeholderWasSelected = isLibraryPlaceholder(selected);
    LibraryPrompts.EntryPlan plan = LibraryPrompts.entryPlan(snapshot);
    modSource.removeAll(libraryHeaders);
    modSource.removeAll(libraryEntries.keySet());
    if (libraryPlaceholder != null) {
      modSource.remove(libraryPlaceholder);
      libraryPlaceholder = null;
    }
    libraryHeaders.clear();
    libraryEntries.clear();
    libraryNoticeLabel.setText(plan.placeholder()
        ? snapshot.readiness().isReady()
            ? i18n.get("game.create.libraryNotice.noMods")
            : libraryPrompts.noticeFor(snapshot.readiness())
        : null);
    FeaturedMod reselect = null;
    if (plan.header()) {
      FeaturedMod header = new FeaturedMod();
      header.setTechnicalName("");
      header.setDisplayName(i18n.get("game.create.libraryHeader"));
      header.setDescription("");
      header.setVisible(true);
      libraryHeaders.add(header);
      modSource.add(header);
    }
    if (plan.placeholder()) {
      libraryPlaceholder = new FeaturedMod();
      libraryPlaceholder.setTechnicalName(LibraryGameInfo.UMBRELLA_FEATURED_MOD);
      libraryPlaceholder.setDisplayName(i18n.get("game.create.libraryPlaceholder"));
      libraryPlaceholder.setDescription(i18n.get("game.create.libraryPlaceholderDescription"));
      libraryPlaceholder.setVisible(true);
      modSource.add(libraryPlaceholder);
      if (placeholderWasSelected) {
        reselect = libraryPlaceholder;
      }
    }
    for (LibraryMod mod : plan.mods()) {
      FeaturedMod entry = new FeaturedMod();
      entry.setTechnicalName(LibraryGameInfo.UMBRELLA_FEATURED_MOD);
      entry.setDisplayName(mod.version().isBlank() ? mod.name() : mod.name() + " " + mod.version());
      entry.setDescription(i18n.get("game.create.libraryDescription"));
      entry.setVisible(true);
      libraryEntries.put(entry, mod);
      modSource.add(entry);
      if (selectedLibraryMod != null && selectedLibraryMod.id().equals(mod.id())
          && selectedLibraryMod.version().equals(mod.version())) {
        reselect = entry;
      }
    }
    if (reselect != null) {
      featuredModListView.getSelectionModel().select(reselect);
    } else if (selectedLibraryMod != null || placeholderWasSelected) {
      selectLastOrDefaultGameType();
    }
    showLibraryNotice();
  }

  /** Whether the entry is the stand-in shown when no Library mods are installed (it can never be hosted). */
  private boolean isLibraryPlaceholder(FeaturedMod mod) {
    return mod != null && mod == libraryPlaceholder;
  }

  /** Says why the Library section offers nothing, only while its entry is selected: the column is small. */
  private void showLibraryNotice() {
    boolean show = isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem());
    libraryNoticeBox.setVisible(show);
    libraryNoticeBox.setManaged(show);
  }

  /** Whether opening Open Annihilation can help: it cannot while there is none, or none that is accepted. */
  private boolean canOpenOaForLibrary() {
    LibrarySnapshot snapshot = libraryService.snapshotProperty().get();
    return snapshot != null
        && (snapshot.readiness().isReady() || libraryPrompts.offersOpenOa(snapshot.readiness()));
  }

  private void setButtonStatesForFeaturedMod(FeaturedMod featuredMod) {
    showLibraryNotice();
    installBlocked.set(false);
    if (isLibraryPlaceholder(featuredMod)) {
      mapPoolListView.getItems().clear();
      setAvailableMaps(featuredMod.getTechnicalName());
      // nothing to host: the install button's spot offers Open Annihilation, to install a Library mod
      installGameButton.setVisible(true);
      installBlocked.set(!canOpenOaForLibrary());
      installGameButton.setStyle("-fx-background-color: -fx-accent");
      installGameButton.setText(i18n.get("library.prompt.openOa"));
      openGameFolderButton.setVisible(false);
      return;
    }
    if (libraryEntries.containsKey(featuredMod)) {
      mapPoolListView.getItems().clear();
      setAvailableMaps(featuredMod.getTechnicalName());
      // the install button's spot offers Open Annihilation instead, to add Library mods and maps
      installGameButton.setVisible(true);
      installGameButton.setStyle("-fx-background-color: -fx-background");
      installGameButton.setText(i18n.get("library.prompt.openOa"));
      openGameFolderButton.setVisible(false);
      return;
    }
    installGameButton.setVisible(true);
    // a Mac player could install such a mod but never play it
    installBlocked.set(preferencesService.isUnplayableOnMac(featuredMod.getTechnicalName()));
    setAvailableMapPools(featuredMod.getTechnicalName());
    setAvailableMaps(featuredMod.getTechnicalName());
    Path installedExePath = preferencesService.getTotalAnnihilation(featuredMod.getTechnicalName()).getInstalledExePath();
    installGameButton.setStyle(installedExePath == null || !Files.isExecutable(installedExePath)
        ? "-fx-background-color: -fx-accent"
        : "-fx-background-color: -fx-background");
    installGameButton.setText(i18n.get("game.create.download", featuredMod.getDisplayName()));
    openGameFolderButton.setVisible(installedExePath != null && Files.exists(installedExePath));
    openGameFolderButton.setText(i18n.get("game.create.openModFolder", featuredMod.getDisplayName()));
    preferencesService.getPreferences().getLastGame().setLastGameType(featuredMod.getTechnicalName());
    preferencesService.storeInBackground();
  }

  private void initMapPoolList() {
    mapPoolListView.setCellFactory(param ->
        new StringListCell<>((q) -> i18n.get(q.getLeaderboard().getNameKey()))
    );
    // Library games are always unrated: there is no ranked choice and no map pool to offer
    BooleanBinding libraryModSelected = Bindings.createBooleanBinding(() -> {
      FeaturedMod selected = featuredModListView.getSelectionModel().getSelectedItem();
      return selected != null && (isLibraryPlaceholder(selected) || LibraryGameInfo.isLibraryMod(selected.getTechnicalName()));
    }, featuredModListView.getSelectionModel().selectedItemProperty());
    rankedEnabledContainer.visibleProperty().bind(libraryModSelected.not());
    // leaves the room to the list and the Library notice
    rankedEnabledContainer.managedProperty().bind(libraryModSelected.not());
    mapPoolListView.managedProperty().bind(libraryModSelected.not());
    rankedEnabledContainer.managedProperty().bind(rankedEnabledContainer.visibleProperty());
    mapPoolListView.visibleProperty().bind(rankedEnabledCheckBox.selectedProperty().and(libraryModSelected.not()));
    mapPoolListView.managedProperty().bind(mapPoolListView.visibleProperty());
    rankedEnabledCheckBox.selectedProperty().addListener((obs, oldValue, newValue) -> {
      if (featuredModListView.getSelectionModel().getSelectedItem() != null) {
        setAvailableMaps(featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName());
      }
      preferencesService.getPreferences().getLastGame().setLastGameRankedEnabled(newValue);
      preferencesService.storeInBackground();
    });

    mapPoolListView.getSelectionModel().selectedItemProperty().addListener((obs,oldValue,newValue) -> {
      setAvailableMaps(featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName());
    });
  }

  private void initRatingBoundaries() {
    Integer lastGameMinRating = preferencesService.getPreferences().getLastGame().getLastGameMinRating();
    Integer lastGameMaxRating = preferencesService.getPreferences().getLastGame().getLastGameMaxRating();

    if (lastGameMinRating != null) {
      minRankingTextField.setText(i18n.number(lastGameMinRating));
    }

    if (lastGameMaxRating != null) {
      maxRankingTextField.setText(i18n.number(lastGameMaxRating));
    }

    minRankingTextField.textProperty().addListener((observable, oldValue, newValue) -> {
      Integer minRating = null;
      if (!newValue.isEmpty()) {
        minRating = Integer.parseInt(newValue);
      }

      preferencesService.getPreferences().getLastGame().setLastGameMinRating(minRating);
      preferencesService.storeInBackground();
    });
    maxRankingTextField.textProperty().addListener((observable, oldValue, newValue) -> {
      Integer maxRating = null;
      if (!newValue.isEmpty()) {
        maxRating = Integer.parseInt(newValue);
      }
      preferencesService.getPreferences().getLastGame().setLastGameMaxRating(maxRating);
      preferencesService.storeInBackground();
    });

    enforceRankingCheckBox.selectedProperty()
        .bindBidirectional(preferencesService.getPreferences().getLastGame().lastGameEnforceRatingProperty());
    enforceRankingCheckBox.selectedProperty().addListener(observable -> preferencesService.storeInBackground());
    enforceRankingContainer.disableProperty().bind(rankedEnabledCheckBox.selectedProperty().not().or(
        rankedEnabledCheckBox.disabledProperty()));
    rankingRangeContainer.disableProperty().bind(enforceRankingContainer.disabledProperty());
  }

  private void selectAppropriateMap() {
    String someMap = preferencesService.getPreferences().getLastGame().getLastMap();
    if (contextGameProperty.get() != null) {
      someMap = contextGameProperty.get().getMapName();
    }
    else if (gameService.getCurrentGame() != null) {
      someMap = gameService.getCurrentGame().getMapName();
    }
    for (MapBean mapBean : mapListView.getItems()) {
      if (mapBean.getMapName().equalsIgnoreCase(someMap)) {
        mapListView.getSelectionModel().select(mapBean);
        mapListView.scrollTo(mapBean);
        return;
      }
    }

    if (mapListView.getItems().isEmpty()) {
      setSelectedMap(null, null, null, getPreviewPlayers());
    }
    else {
      mapListView.getSelectionModel().selectFirst();
      mapListView.scrollTo(0);
    }
  }

  public void setGameTitle() {
    if ("UPDATE_GW".equals(getInteractionLevel()) && gameService.getCurrentGame() != null) {
      titleTextField.setText(gameService.getCurrentGame().getTitle());
    }
    else {
      titleTextField.setText(Strings.nullToEmpty(preferencesService.getPreferences().getLastGame().getLastGameTitle()));
    }
    validateTitle(titleTextField.getText());
  }

  private void selectLastOrDefaultGameType() {
    JavaFxUtil.assertApplicationThread();
    String lastGameMod = preferencesService.getPreferences().getLastGame().getLastGameType();
    if (gameService.getCurrentGame() != null) {
      lastGameMod = gameService.getCurrentGame().getFeaturedMod();
    }
    if (lastGameMod == null) {
      lastGameMod = KnownFeaturedMod.DEFAULT.getTechnicalName();
    }

    for (FeaturedMod mod : featuredModListView.getItems()) {
      if (!isLibraryPlaceholder(mod) && Objects.equals(mod.getTechnicalName(), lastGameMod)) {
        featuredModListView.getSelectionModel().select(mod);
        featuredModListView.scrollTo(mod);
        break;
      }
    }
  }

  public void onRandomMapButtonClicked() {
    int mapIndex = (int) (Math.random() * filteredMapBeans.size());
    mapListView.getSelectionModel().select(mapIndex);
    mapListView.scrollTo(mapIndex);
  }

  public void onCreateButtonClicked() {
    if (isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem())) {
      return;
    }
    MapBean selectedMap = mapListView.getSelectionModel().getSelectedItem();
    onCloseButtonClicked();
    if (libraryEntries.containsKey(featuredModListView.getSelectionModel().getSelectedItem())) {
      hostLibraryGame(selectedMap);
    } else if (mapService.isOfficialMap(selectedMap.getMapName())) {
      hostGame(selectedMap);
    } else {
      String modTechnical = featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName();
      mapService.optionalEnsureMapLatestVersion(modTechnical, selectedMap)
            .exceptionally(throwable -> {
              log.error("error when updating the map", throwable);
              return selectedMap;
            })
            .thenApply(ensuredMap -> ensuredMap == null ? selectedMap : ensuredMap)
            .thenAccept(this::hostGame);
    }
  }

  /** Hosts an unrated OA game of the selected Library mod, sending the mod identity and sim hash with it. */
  private void hostLibraryGame(MapBean map) {
    FeaturedMod entry = featuredModListView.getSelectionModel().getSelectedItem();
    LibraryMod mod = libraryEntries.get(entry);
    // checks the player's OA and the mod once more (it may have changed since the dialog opened) and explains if not
    libraryPrompts.checkHost(mod, () -> hostLibraryGame(map, entry, mod));
  }

  private void hostLibraryGame(MapBean map, FeaturedMod entry, LibraryMod mod) {
    libraryService.hostInfo(mod)
        .thenCompose(info -> gameService.hostGame(new NewGameInfo(
            titleTextField.getText(),
            Strings.emptyToNull(passwordTextField.getText()),
            entry,
            null,
            map.getMapName(),
            emptySet(),
            onlyForFriendsCheckBox.isSelected() ? GameVisibility.PRIVATE : GameVisibility.PUBLIC,
            null,
            null,
            false,
            liveReplayOptionComboBox.getSelectionModel().getSelectedItem().getDelaySeconds(),
            DEFAULT_RATING_TYPE,
            null,
            maxPlayersComboBox.getValue(),
            info)))
        .exceptionally(throwable -> {
          log.warn("Library game could not be hosted", throwable);
          notificationService.addImmediateErrorNotification(throwable, "game.create.failed");
          return null;
        });
  }

  private void hostGame(MapBean map) {
    Integer minRating = null;
    Integer maxRating = null;

    boolean enforceRating = enforceRankingCheckBox.isSelected() && rankedEnabledCheckBox.isSelected() && !rankedEnabledCheckBox.isDisabled();
    boolean enableRatingRange = rankedEnabledCheckBox.isSelected() && !rankedEnabledCheckBox.isDisabled();

    if (enableRatingRange && !minRankingTextField.getText().isEmpty()) {
      minRating = Integer.parseInt(minRankingTextField.getText());
    }

    if (enableRatingRange && !maxRankingTextField.getText().isEmpty()) {
      maxRating = Integer.parseInt(maxRankingTextField.getText());
    }

    NewGameInfo newGameInfo = new NewGameInfo(
        titleTextField.getText(),
        Strings.emptyToNull(passwordTextField.getText()),
        featuredModListView.getSelectionModel().getSelectedItem(),
        featuredModListView.getSelectionModel().getSelectedItem().getGitBranch(),
        map.getMapName(),
        emptySet(),
        onlyForFriendsCheckBox.isSelected() ? GameVisibility.PRIVATE : GameVisibility.PUBLIC,
        minRating,
        maxRating,
        enforceRating,
        liveReplayOptionComboBox.getSelectionModel().getSelectedItem().getDelaySeconds(),
        rankedEnabledCheckBox.isSelected()
            ? mapPoolListView.getSelectionModel().getSelectedItem().getLeaderboard().getTechnicalName()
            : DEFAULT_RATING_TYPE,
        null,
        maxPlayersComboBox.getValue());

    gameService.hostGame(newGameInfo).exceptionally(throwable -> {
      log.warn("Game could not be hosted", throwable);
      notificationService.addImmediateErrorNotification(throwable, "game.create.failed");
      return null;
    });

    if (reservedSlotsCheckBox.isSelected()) {
      gameService.applyReservedSlotsOnceStaging(true, new ArrayList<>(reservedPlayerIds));
    }
  }

  /** Updating the staging game of an Open Annihilation Library mod. */
  private boolean isLibraryStagingUpdate() {
    Game current = gameService.getCurrentGame();
    return "UPDATE".equals(interactionLevelProperty.get()) && current != null
        && LibraryGameInfo.isLibraryMod(current.getFeaturedMod());
  }

  /**
   * The rating type an Update of a staging game sends. A Library game is always unrated and has no map pools (the
   * ranked box stays ticked but disabled), and a ranked game whose pool selection is empty falls back to global.
   */
  static String stagingRatingType(boolean libraryUpdate, boolean rankedEnabled, @javax.annotation.Nullable MatchmakingQueue selectedPool) {
    if (libraryUpdate || !rankedEnabled || selectedPool == null) {
      return DEFAULT_RATING_TYPE;
    }
    return selectedPool.getLeaderboard().getTechnicalName();
  }

  public void onUpdateButtonClicked() {
    if (isLibraryPlaceholder(featuredModListView.getSelectionModel().getSelectedItem())) {
      return;
    }

    if (this.selectGalacticWarMapEvent.get() != null) {
      Optional<MapBean> selectedMap = getCurrentSelectedMap();
      selectedMap.ifPresent(mapBean ->
        notificationService.addNotification(new ImmediateNotification(i18n.get("galactic_war.confirm_change_map.title"),
            i18n.get("galactic_war.confirm_change_map.text",
                selectGalacticWarMapEvent.get().getPlanet().getName(), selectedMap.get().getMapName()),
            Severity.INFO,
            asList(
                new Action(i18n.get("yes"), ev -> {
                  fafService.setGalacticWarMap(
                      selectGalacticWarMapEvent.get().getGalaxyTechnicalName(), selectGalacticWarMapEvent.get().getPlanet().getName(), mapBean.getMapName()
                  );
                  onCloseButtonClicked();
                }),
                new Action(i18n.get("no"), ev -> {
                })
            )))
      );
      return;
    }

    Integer minRating;
    Integer maxRating;

    boolean enforceRating = enforceRankingCheckBox.isSelected() && rankedEnabledCheckBox.isSelected() && !rankedEnabledCheckBox.isDisabled();
    boolean enableRatingRange = rankedEnabledCheckBox.isSelected() && !rankedEnabledCheckBox.isDisabled();

    if (enableRatingRange && !minRankingTextField.getText().isEmpty()) {
      minRating = Integer.parseInt(minRankingTextField.getText());
    } else {
      minRating = null;
    }

    if (enableRatingRange && !maxRankingTextField.getText().isEmpty()) {
      maxRating = Integer.parseInt(maxRankingTextField.getText());
    } else {
      maxRating = null;
    }

    MapBean selectedMap = mapListView.getSelectionModel().getSelectedItem();
    boolean libraryUpdate = isLibraryStagingUpdate();
    // Read the dialog now, on the FX thread: whatever is read inside the callback below fails silently
    String ratingType = stagingRatingType(libraryUpdate, rankedEnabledCheckBox.isSelected(),
        mapPoolListView.getSelectionModel().getSelectedItem());
    String title = titleTextField.getText();
    LiveReplayOption liveReplayOption = liveReplayOptionComboBox.getSelectionModel().getSelectedItem();
    String password = passwordTextField.getText();
    Integer maxPlayers = maxPlayersComboBox.getValue();

    // A Library game's map is OA's, not a TAF map to download
    java.util.concurrent.CompletableFuture<?> mapReady = libraryUpdate
        ? java.util.concurrent.CompletableFuture.completedFuture(null)
        : mapService.optionalEnsureMap(
            featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName(),
            selectedMap, null, null);
    mapReady
        .thenRun(() -> gameService.updateSettingsForStagingGame(
            title, selectedMap.getMapName(), ratingType, liveReplayOption, password, maxPlayers,
            enforceRating, minRating, maxRating
            ))
        .exceptionally(throwable -> {
          log.warn("Game settings could not be updated", throwable);
          notificationService.addImmediateErrorNotification(throwable, "game.create.failed");
          return null;
        });

    // Apply reserved-slots state. The checkbox toggle handler doesn't send
    // anything to the server (it'd be too eager); we batch the apply here on
    // Update click. Also re-send the player list — manage-popup-close already
    // sends it eagerly, but doing it again here is idempotent and covers the
    // case where the user toggled the checkbox without opening the popup.
    fafService.setReservedSlotsEnabled(reservedSlotsCheckBox.isSelected());
    if (reservedSlotsCheckBox.isSelected()) {
      gameService.sendReservedPlayers(new ArrayList<>(reservedPlayerIds));
    }
  }

  public Pane getRoot() {
    return createGameRoot;
  }

  void resetMapSearch() {
    mapSearchTextField.clear();
  }

  void setMapSearch(String spec) {
    mapSearchTextField.setText(spec);
  }

  void setMapSearch(List<String> specs) {
    mapSearchTextField.setText("regex:" + String.join(";", specs));
  }

  /**
   * @return returns true of the map was found and false if not
   */
  boolean selectMap(String mapName) {
    Optional<MapBean> mapBeanOptional = mapListView.getItems().stream().filter(mapBean -> mapBean.getMapName().equalsIgnoreCase(mapName)).findAny();
    if (mapBeanOptional.isEmpty()) {
      return false;
    }
    mapListView.getSelectionModel().select(mapBeanOptional.get());
    mapListView.scrollTo(mapBeanOptional.get());
    return true;
  }

  /** Cleanup runnable for the most recent {@link #selectMapWhenAvailable} call. */
  private Runnable pendingMapSelectionCleanup;

  /**
   * Like {@link #selectMap(String)}, but if the map list isn't yet populated (because
   * a featured-mod switch is still loading installed maps asynchronously), installs a
   * one-shot listener that selects the map as soon as it appears. Watches both the
   * items property (replaced when the available-maps list is rebuilt) and the contents
   * of the current items list (mutated as installed maps are scanned).
   *
   * Any prior pending request is cancelled.
   */
  void selectMapWhenAvailable(String mapName) {
    if (pendingMapSelectionCleanup != null) {
      pendingMapSelectionCleanup.run();
      pendingMapSelectionCleanup = null;
    }

    if (selectMap(mapName)) {
      return;
    }

    final javafx.collections.ListChangeListener<MapBean>[] contentListenerRef = new javafx.collections.ListChangeListener[1];
    final ChangeListener<javafx.collections.ObservableList<MapBean>>[] propListenerRef = new ChangeListener[1];

    Runnable cleanup = () -> {
      if (mapListView.getItems() != null && contentListenerRef[0] != null) {
        mapListView.getItems().removeListener(contentListenerRef[0]);
      }
      if (propListenerRef[0] != null) {
        mapListView.itemsProperty().removeListener(propListenerRef[0]);
      }
      pendingMapSelectionCleanup = null;
    };

    contentListenerRef[0] = c -> {
      if (selectMap(mapName)) {
        cleanup.run();
      }
    };
    propListenerRef[0] = (obs, oldList, newList) -> {
      if (oldList != null) oldList.removeListener(contentListenerRef[0]);
      if (newList != null) newList.addListener(contentListenerRef[0]);
      if (selectMap(mapName)) {
        cleanup.run();
      }
    };

    mapListView.itemsProperty().addListener(propListenerRef[0]);
    if (mapListView.getItems() != null) {
      mapListView.getItems().addListener(contentListenerRef[0]);
    }
    pendingMapSelectionCleanup = cleanup;

    // Race guard: items may have been populated between our first try and listener install.
    if (selectMap(mapName)) {
      cleanup.run();
    }
  }

  void setOnCloseButtonClickedListener(Runnable onCloseButtonClickedListener) {
    this.onCloseButtonClickedListener = onCloseButtonClickedListener;
  }

  public void onMapAPreviewPaneClicked(MouseEvent mouseEvent) {
    ContextMenu contextMenu = new ContextMenu();
    MenuItem menuItem = new MenuItem();
    menuItem.setText(i18n.get("map.preview.update"));
    menuItem.setOnAction((param) -> {
      mapService.resetPreviews(mapListView.getSelectionModel().getSelectedItem().getMapName());
      setSelectedMap(
          mapListView.getSelectionModel().getSelectedItem(),
          mapPreviewTypeComboBox.getSelectionModel().getSelectedItem(),
          mapPreviewOverlayComboBox.getSelectionModel().getSelectedItem(),
          getPreviewPlayers());
    });
    contextMenu.getItems().add(menuItem);

    menuItem = new MenuItem();
    menuItem.setText(i18n.get("map.preview.download"));
    menuItem.setOnAction((param) -> onDownloadMapButtonClicked(null));
    contextMenu.getItems().add(menuItem);

    contextMenu.show(this.getRoot().getScene().getWindow(), mouseEvent.getScreenX(), mouseEvent.getScreenY());
  }

  public void onDownloadMapButtonClicked(ActionEvent actionEvent) {
    mapService.ensureMapLatestVersion(
        featuredModListView.getSelectionModel().getSelectedItem().getTechnicalName(),
        mapListView.getSelectionModel().getSelectedItem())
        .thenRun(() -> {
          mapService.resetPreviews(mapListView.getSelectionModel().getSelectedItem().getMapName());
          JavaFxUtil.runLater(() -> setSelectedMap(
              mapListView.getSelectionModel().getSelectedItem(),
              mapPreviewTypeComboBox.getSelectionModel().getSelectedItem(),
              mapPreviewOverlayComboBox.getSelectionModel().getSelectedItem(),
              getPreviewPlayers()));
        });
  }

  public void onInstallSelectedModClicked(ActionEvent actionEvent) {
    FeaturedMod fm = null;
    if (featuredModListView.getSelectionModel().getSelectedItem() != null) {
      fm = featuredModListView.getSelectionModel().getSelectedItem();
    }
    if (fm != null && (libraryEntries.containsKey(fm) || isLibraryPlaceholder(fm))) {
      libraryPrompts.openOa();
      return;
    }
    if (fm != null) {
      CompletableFuture<Path> future = new CompletableFuture();
      eventBus.post(new GameDirectoryChooseEvent(fm.getTechnicalName(), future));
      future.thenRun(() -> Platform.runLater(() -> setButtonStatesForFeaturedMod(
          featuredModListView.getSelectionModel().getSelectedItem())));
    }
  }

  public void onOpenGameFolderClicked(ActionEvent actionEvent) {
    FeaturedMod fm = null;
    if (featuredModListView.getSelectionModel().getSelectedItem() != null) {
      fm = featuredModListView.getSelectionModel().getSelectedItem();
    }
    if (fm != null) {
      TotalAnnihilationPrefs taPrefs = preferencesService.getTotalAnnihilation(fm.getTechnicalName());
      if (Files.exists(taPrefs.getInstalledPath())) {
        platformService.reveal(taPrefs.getInstalledPath());
      }
    }
  }

  public void showMapPreviewContextButton(MouseEvent mouseEvent) {
    mapPreviewContextButton.setVisible(true);
  }

  public void hideMapPreviewContextButton(MouseEvent mouseEvent) {
    mapPreviewContextButton.setVisible(false);
  }

  public void setRankedEnabled(boolean enabled) {
    rankedEnabledCheckBox.setSelected(enabled);
  }

  public CompletableFuture<Void> setSelectedMod(String modTechnical) {
    final CompletableFuture<Void> done = new CompletableFuture<>();
    modService.getFeaturedMod(modTechnical)
            .thenAccept(fm -> JavaFxUtil.runLater(() -> {
              OptionalInt idx = IntStream.range(0, featuredModListView.getItems().size())
                  .filter(i -> featuredModListView.getItems()
                      .get(i)
                      .getTechnicalName()
                      .equals(fm.getTechnicalName()))
                  .findFirst();
              if (idx.isPresent()) {
                featuredModListView.getSelectionModel().select(idx.getAsInt());
              }
              done.complete(null);
            }));
    return done;
  }

  public void setSelectedMapPool(Integer id) {
    Optional<MatchmakingQueue> queue = mapPoolListView.getItems().stream()
        .filter(q -> q.getQueueId() == id)
        .findAny();
    queue.ifPresent(matchmakingQueue -> mapPoolListView.getSelectionModel().select(matchmakingQueue));
  }

  public void setFriendsOnly(boolean friendsOnly) {
    this.onlyForFriendsCheckBox.setSelected(friendsOnly);
  }

  public void setPassword(String password) {
    this.passwordTextField.setText(password);
  }

  /**
   * Apply optional preset values from a HostGameEvent. Used when launching a tournament
   * game so the dialog comes up with the correct mod, team size, ranked mode, etc.
   * The transient title is set without persisting to the user's last-game preference.
   */
  public void applyHostGamePresets(HostGameEvent event) {
    if (event == null) return;

    if (event.getPresetFeaturedMod() != null) {
      setSelectedMod(event.getPresetFeaturedMod());
    }
    if (event.getPresetMaxPlayers() != null) {
      maxPlayersComboBox.getSelectionModel().select(event.getPresetMaxPlayers());
    }
    if (event.getPresetRanked() != null) {
      rankedEnabledCheckBox.setSelected(event.getPresetRanked());
    }
    if (event.getPresetFriendsOnly() != null) {
      onlyForFriendsCheckBox.setSelected(event.getPresetFriendsOnly());
    }
    if (event.getPresetEnforceRating() != null) {
      enforceRankingCheckBox.setSelected(event.getPresetEnforceRating());
    }
    if (event.getPresetMinRating() != null) {
      minRankingTextField.setText(event.getPresetMinRating());
    }
    if (event.getPresetMaxRating() != null) {
      maxRankingTextField.setText(event.getPresetMaxRating());
    }
    if (event.getPresetPassword() != null) {
      passwordTextField.setText(event.getPresetPassword());
    }
    if (event.getPresetTransientTitle() != null) {
      // Bypass the title-persistence listener so the user's saved title isn't overwritten
      suppressTitlePersistence = true;
      try {
        titleTextField.setText(event.getPresetTransientTitle());
      } finally {
        suppressTitlePersistence = false;
      }
    }
  }
}
