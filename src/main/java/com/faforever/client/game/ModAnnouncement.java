package com.faforever.client.game;

import com.faforever.client.leaderboard.LeaderboardService;
import com.faforever.client.update.ClientConfiguration;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

import java.util.Comparator;
import java.util.function.Function;

/**
 * An announcement ("a new version of this mod is out", "tournament on Sunday") that is listed among the custom games.
 * It may be about one featured mod, or have an empty {@link #getFeaturedMod()}.
 * It is a {@link Game} only so that it fits into the games table and tiles; the server knows nothing about it.
 */
public class ModAnnouncement extends Game {

  @Getter
  private final ClientConfiguration.Announcement configuration;
  @Getter
  private final String text;
  /** Whether the user is offered to update the mod. */
  @Getter
  private final boolean updateOffered;

  /** @param id must be negative, so that it can't be mistaken for a real game */
  ModAnnouncement(int id, ClientConfiguration.Announcement configuration) {
    this.configuration = configuration;
    setId(id);
    setFeaturedMod(StringUtils.defaultIfBlank(configuration.getModTechnical(), ""));
    setTitle(configuration.getTitle());
    setHost("");
    // "unranked", so no trophy in the table
    setRatingType(LeaderboardService.DEFAULT_RATING_TYPE);
    // no map preview
    setReplayDelaySeconds(-1);
    this.text = configuration.getText() == null ? "" : configuration.getText();
    this.updateOffered = hasMod() && !Boolean.FALSE.equals(configuration.getUpdateButton());
  }

  public boolean hasMod() {
    return !getFeaturedMod().isEmpty();
  }

  /** Orders announcements before all games, whichever way the games are sorted. */
  static <T> Comparator<T> announcementsFirst(Function<T, Game> toGame, Comparator<? super T> gameComparator) {
    return Comparator.<T, Boolean>comparing(item -> !(toGame.apply(item) instanceof ModAnnouncement))
        .thenComparing((a, b) -> toGame.apply(a) instanceof ModAnnouncement ? 0 : gameComparator.compare(a, b));
  }
}
