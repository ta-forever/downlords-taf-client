package com.faforever.client.player;

import com.faforever.client.game.Game;
import com.faforever.client.game.PlayerStatus;
import com.faforever.client.remote.domain.GameStatus;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertSame;

public class PlayerTest {
  private Player instance;

  @Before
  public void setUp() {
    instance = new Player("junit");
  }

  @Test
  public void statusIsTheOneTheServerReports() {
    for (var state : com.faforever.client.remote.domain.PlayerStatus.values()) {
      instance.updateFromDto(dto(state));
      assertSame(PlayerStatus.valueOf(state.name()), instance.getStatus());
    }
  }

  /** The server reports a player's status; it is not derived from the game they are in. */
  @Test
  public void settingTheGameLeavesTheStatusAlone() {
    instance.updateFromDto(dto(com.faforever.client.remote.domain.PlayerStatus.JOINED));

    Game game = new Game();
    game.setStatus(GameStatus.LIVE);
    instance.setGame(game);
    assertSame(PlayerStatus.JOINED, instance.getStatus());

    instance.setGame(null);
    assertSame(PlayerStatus.JOINED, instance.getStatus());
  }

  private static com.faforever.client.remote.domain.Player dto(com.faforever.client.remote.domain.PlayerStatus state) {
    var dto = new com.faforever.client.remote.domain.Player();
    dto.setLogin("junit");
    dto.setNumberOfGames(0);
    dto.setCurrentGameUid(-1);
    dto.setState(state);
    return dto;
  }
}
