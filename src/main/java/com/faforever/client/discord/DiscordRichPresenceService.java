package com.faforever.client.discord;

import com.faforever.client.config.ClientProperties;
import com.faforever.client.game.Game;
import com.faforever.client.mod.ModService;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.remote.domain.GameStatus;
import com.google.gson.Gson;
import lombok.extern.slf4j.Slf4j;
import net.arikia.dev.drpc.DiscordRPC;
import net.arikia.dev.drpc.DiscordRichPresence;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Service;

import java.text.MessageFormat;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Timer;
import java.util.TimerTask;

@Slf4j
@Service
public class DiscordRichPresenceService implements DisposableBean {
  private static final String HOSTING = "Hosting";
  private static final String WAITING = "Waiting";
  private static final String PLAYING = "Playing";
  /**
   * It is suggested as per the library's GitHub page to look for callbacks every 5 seconds.
   * @see <a href="https://github.com/Vatuu/discord-rpc">Projects GitHubPage</a>
   */
  private static final int INITIAL_DELAY_FOR_CALLBACK_MILLIS = 5000;
  private static final int PERIOD_FOR_CALLBACK_MILLIS = 5000;

  private final ClientProperties clientProperties;
  private final PlayerService playerService;
  private final PreferencesService preferencesService;
  private final ModService modService;
  private final Timer timer;
  /** False when the native Discord library cannot be loaded, e.g. on Apple silicon, which it has no build for. */
  private volatile boolean available;


  public DiscordRichPresenceService(PlayerService playerService, DiscordEventHandler discordEventHandler,
                                    ClientProperties clientProperties, PreferencesService preferencesService,
                                    ModService modService) {
    this.playerService = playerService;
    this.clientProperties = clientProperties;
    this.preferencesService = preferencesService;
    this.modService = modService;
    this.timer = new Timer("Discord RPC", true);
    String applicationId = clientProperties.getDiscord().getApplicationId();
    if (applicationId == null) {
      return;
    }
    try {
      DiscordRPC.discordInitialize(applicationId, discordEventHandler, true);
      available = true;
      timer.schedule(new TimerTask() {
        @Override
        public void run() {
          DiscordRPC.discordRunCallbacks();
        }
      }, INITIAL_DELAY_FOR_CALLBACK_MILLIS, PERIOD_FOR_CALLBACK_MILLIS);
    } catch (Throwable t) {
      //TODO: report to bugsnap
      log.error("Error in discord init", t);
    }
  }

  public void updatePlayedGameTo(Game game, int currentPlayerId, String currentPlayerName) {
    log.debug("Updating discord rich presence game info");
    if (!available) {
      return;
    }
    if (game == null || game.getStatus() == GameStatus.ENDED || game.getTeams() == null) {
      DiscordRPC.discordClearPresence();
      return;
    }
    this.modService.getFeaturedMod(game.getFeaturedMod()).thenAccept(mod -> {
      DiscordRichPresence.Builder discordRichPresence = new DiscordRichPresence.Builder(getDiscordState(game));
      discordRichPresence.setDetails(MessageFormat.format("{0} | {1}", mod.getDisplayName(), game.getTitle()));
      discordRichPresence.setParty(String.valueOf(game.getId()), game.getNumPlayers(), game.getMaxPlayers());
      discordRichPresence.setSmallImage(clientProperties.getDiscord().getSmallImageKey(), "");
      discordRichPresence.setBigImage(clientProperties.getDiscord().getBigImageKey(), "");
      String joinSecret = null;
      String spectateSecret = null;
      if (game.isOpen() && !preferencesService.getPreferences().isDisallowJoinsViaDiscord()) {
        joinSecret = new Gson().toJson(new DiscordJoinSecret(game.getId()));
      }

      if (game.isInProgress() && game.getStartTime() != null && game.getStartTime().isAfter(Instant.now().plus(5, ChronoUnit.MINUTES))) {
        spectateSecret = new Gson().toJson(new DiscordSpectateSecret(game.getId()));
      }

      discordRichPresence.setSecrets(joinSecret, spectateSecret);

      if (game.getStartTime() != null) {
        discordRichPresence.setStartTimestamps(game.getStartTime().toEpochMilli());
      } else if (game.isInProgress()) {
        discordRichPresence.setStartTimestamps(Instant.now().toEpochMilli());
      }
      DiscordRichPresence update = discordRichPresence.build();
      DiscordRPC.discordUpdatePresence(update);
    }).exceptionally(throwable -> {
      //TODO: report to bugsnap
      log.error("Error reporting game status to discord", throwable);
      return null;
    });
  }

  private String getDiscordState(Game game) {
    //I want no internationalisation in here as it should always be English
    if (game.isOpen()) {
      boolean isHost = game.getHost().equals(playerService.getCurrentPlayer().orElseThrow(() -> new IllegalStateException("Player must have been set")).getUsername());
      return isHost ? HOSTING : WAITING;
    }
    return PLAYING;
  }

  @Override
  public void destroy() {
    if (available) {
      DiscordRPC.discordShutdown();
    }
    timer.cancel();
  }

  public void clearGameInfo() {
    if (!available) {
      return;
    }
    try {
      DiscordRPC.discordClearPresence();
    } catch (Throwable t) {
      log.error("Error cleaning game info for discord", t);
    }
  }
}
