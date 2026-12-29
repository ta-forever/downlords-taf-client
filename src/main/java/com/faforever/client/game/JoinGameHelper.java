package com.faforever.client.game;

import com.faforever.client.discord.DiscordJoinEvent;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.i18n.I18n;
import com.faforever.client.leaderboard.LeaderboardRating;
import com.faforever.client.library.LibraryGameInfo;
import com.faforever.client.library.LibraryPrompts;
import com.faforever.client.notification.Action;
import com.faforever.client.notification.ImmediateNotification;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.notification.Severity;
import com.faforever.client.player.Player;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.reporting.ReportingService;
import com.faforever.client.theme.UiService;
import com.faforever.client.ui.StageHolder;
import com.faforever.client.ui.preferences.event.GameDirectoryChooseEvent;
import com.faforever.client.util.RatingUtil;
import com.google.common.eventbus.EventBus;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static java.util.Arrays.asList;

@Component
@Slf4j
public class JoinGameHelper {

  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final I18n i18n;
  private final PlayerService playerService;
  private final GameService gameService;
  private final PreferencesService preferencesService;
  private final NotificationService notificationService;
  private final ReportingService reportingService;
  private final UiService uiService;
  private final EventBus eventBus;
  private final LibraryPrompts libraryPrompts;

  public JoinGameHelper(I18n i18n, PlayerService playerService, GameService gameService, PreferencesService preferencesService, NotificationService notificationService, ReportingService reportingService, UiService uiService, EventBus eventBus, LibraryPrompts libraryPrompts) {
    this.i18n = i18n;
    this.playerService = playerService;
    this.gameService = gameService;
    this.preferencesService = preferencesService;
    this.notificationService = notificationService;
    this.reportingService = reportingService;
    this.uiService = uiService;
    this.eventBus = eventBus;
    this.libraryPrompts = libraryPrompts;
  }

  public void join(Game game) {
    this.join(game, null, false);
  }

  public void join(Game game, String password, boolean ignoreRating) {
    join(game, password, ignoreRating, false);
  }

  /**
   * @param libraryChecked whether a Library mod game has already been checked against the player's Open Annihilation
   *                       (so the password and rating steps do not ask again)
   */
  private void join(Game game, String password, boolean ignoreRating, boolean libraryChecked) {
    boolean libraryGame = LibraryGameInfo.isLibraryMod(game.getFeaturedMod()) && game.getLibrary() != null;
    if (libraryGame && !libraryChecked) {
      // can the player's OA play it? Explains what to install or finish in OA if not. TAF never installs Library mods.
      libraryPrompts.checkJoin(game.getLibrary(), () -> join(game, password, ignoreRating, true));
      return;
    }
    Player currentPlayer = playerService.getCurrentPlayer().orElseThrow(() -> new IllegalStateException("Player has not been set"));
    int playerRating = RatingUtil.getRoundedLeaderboardRating(currentPlayer, game.getRatingType());
    // Quoting a placement player's own number back at them is meaningless — with the prior at
    // 1000/500 it opens at -500 — so the confirmation names the state instead. The bounds check
    // itself is unchanged: it is a warning with a "join anyway" action, not a hard block.
    LeaderboardRating currentRating = currentPlayer.getLeaderboardRatings().get(game.getRatingType());
    boolean ratingUnestablished = currentRating == null || RatingUtil.isInPlacement(currentRating);

    if (!libraryGame && preferencesService.isUnplayableOnMac(game.getFeaturedMod())) {
      notificationService.addImmediateWarnNotification("mac.modNotSupported", game.getFeaturedMod());
      return;
    }

    if (!libraryGame && !preferencesService.isGameExeValid(game.getFeaturedMod())) {
      CompletableFuture<Path> gameDirectoryFuture = new CompletableFuture<>();
      eventBus.post(new GameDirectoryChooseEvent(game.getFeaturedMod(), gameDirectoryFuture));
      gameDirectoryFuture.thenAccept(path -> Optional.ofNullable(path).ifPresent(path1 -> join(game, password, ignoreRating, libraryChecked)));
      return;
    }

    boolean minRatingViolated = game.getMinRating() != null && playerRating < game.getMinRating();
    boolean maxRatingViolated = game.getMaxRating() != null && playerRating > game.getMaxRating();

    if (!ignoreRating && (minRatingViolated || maxRatingViolated)) {
      showRatingOutOfBoundsConfirmation(playerRating, ratingUnestablished, game, password, libraryGame);
      return;
    }

    if (game.isPasswordProtected() && password == null) {
      EnterPasswordController enterPasswordController = uiService.loadFxml("theme/enter_password.fxml");
      enterPasswordController.setOnPasswordEnteredListener((g, p, ignore) -> join(g, p, ignore, libraryGame));
      enterPasswordController.setGame(game);
      enterPasswordController.setIgnoreRating(ignoreRating);
      enterPasswordController.showPasswordDialog(StageHolder.getStage());
    } else {
      gameService.joinGame(game, password)
          .exceptionally(throwable -> {
            logger.warn("Game could not be joined", throwable);
            notificationService.addImmediateErrorNotification(throwable, "games.couldNotJoin");
            return null;
          });
    }
  }

  private void showRatingOutOfBoundsConfirmation(int playerRating, boolean ratingUnestablished,
                                                Game game, String password, boolean libraryChecked) {
    notificationService.addNotification(new ImmediateNotification(
        i18n.get("game.joinGameRatingConfirmation.title"),
        ratingUnestablished
            ? i18n.get("game.joinGameRatingConfirmation.textUnrated", game.getMinRating(), game.getMaxRating())
            : i18n.get("game.joinGameRatingConfirmation.text", game.getMinRating(), game.getMaxRating(), playerRating),
        Severity.INFO,
        asList(
            new Action(i18n.get("game.join"), event -> this.join(game, password, true, libraryChecked)),
            new Action(i18n.get("game.cancel"))
        )
    ));
  }

  public void join(int gameId) {
    Game game = gameService.getByUid(gameId);
    if (game == null) {
      log.warn("Could not join game {} because it is not in the local game list", gameId);
      notificationService.addImmediateWarnNotification("game.couldNotJoin", gameId);
      return;
    }

    join(game);
  }

  @EventListener
  public void onDiscordGameJoinEvent(DiscordJoinEvent discordJoinEvent) {
    Integer gameId = discordJoinEvent.getGameId();
    boolean disallowJoinsViaDiscord = preferencesService.getPreferences().isDisallowJoinsViaDiscord();
    if (disallowJoinsViaDiscord) {
      log.debug("Join was requested via Discord but was rejected due to it being disabled in settings");
      return;
    }
    JavaFxUtil.runLater(() -> join(gameId));
  }
}
