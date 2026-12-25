package com.faforever.client.api;

import com.faforever.client.FafClientApplication;
import com.faforever.client.api.dto.AchievementDefinition;
import com.faforever.client.api.dto.AchievementType;
import com.faforever.client.api.dto.Clan;
import com.faforever.client.api.dto.CoopMission;
import com.faforever.client.api.dto.CoopResult;
import com.faforever.client.api.dto.FeaturedModFile;
import com.faforever.client.api.dto.FeaturedModVersion;
import com.faforever.client.api.dto.Game;
import com.faforever.client.api.dto.GameReview;
import com.faforever.client.api.dto.Leaderboard;
import com.faforever.client.api.dto.LeaderboardEntry;
import com.faforever.client.api.dto.LeaderboardRatingJournal;
import com.faforever.client.api.dto.Map;
import com.faforever.client.api.dto.MapPoolAssignment;
import com.faforever.client.api.dto.MapVersion;
import com.faforever.client.api.dto.MapVersionReview;
import com.faforever.client.api.dto.MatchmakerQueue;
import com.faforever.client.api.dto.MatchmakerQueueMapPool;
import com.faforever.client.api.dto.MeResult;
import com.faforever.client.api.dto.Mod;
import com.faforever.client.api.dto.ModReviewsSummary;
import com.faforever.client.api.dto.ModVersion;
import com.faforever.client.api.dto.ModVersionReview;
import com.faforever.client.api.dto.ModerationReport;
import com.faforever.client.api.dto.Player;
import com.faforever.client.api.dto.PlayerAchievement;
import com.faforever.client.api.dto.PlayerEvent;
import com.faforever.client.api.dto.Tournament;
import com.faforever.client.api.dto.TutorialCategory;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.util.Tuple;
import com.faforever.client.vault.search.SearchController.SearchConfig;
import com.faforever.client.vault.search.SearchController.SortConfig;
import com.faforever.commons.io.ByteCountListener;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Lazy
@Component
@Profile(FafClientApplication.PROFILE_OFFLINE)
// NOSONAR
public class MockFafApiAccessor implements FafApiAccessor {

  @Override
  public List<PlayerAchievement> getPlayerAchievements(int playerId) {
    return List.of();
  }

  @Override
  public List<PlayerEvent> getPlayerEvents(int playerId) {
    return null;
  }

  @Override
  public List<AchievementDefinition> getAchievementDefinitions() {
    return List.of();
  }

  @Override
  public AchievementDefinition getAchievementDefinition(String achievementId) {
    AchievementDefinition achievementDefinition = new AchievementDefinition();
    achievementDefinition.setName("Mock achievement");
    achievementDefinition.setDescription("Congratulations! You read this text.");
    achievementDefinition.setType(AchievementType.STANDARD);
    return achievementDefinition;
  }

  @Override
  public void authorize(int playerId, String username, String password) {

  }

  @Override
  public String getAccessToken() {
    return "<access token>";
  }

  @Override
  public List<Mod> getMods() {
    Player uploader = new Player();
    return Arrays.asList(
        new Mod("1", "Mod Number One", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("2", "Mod Number Two", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("3", "Mod Number Three", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("4", "Mod Number Four", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("5", "Mod Number Five", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("6", "Mod Number Six", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("7", "Mod Number Seven", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary()),
        new Mod("8", "Mod Number Eight", "Mock", OffsetDateTime.now(), OffsetDateTime.now(), uploader, List.of(), mod(), modReviewsSummary())
    );
  }

  @Override
  public List<Leaderboard> getLeaderboards() {
    return List.of(
        new Leaderboard("1", OffsetDateTime.now(), OffsetDateTime.now(), "mock", "mock", "mock", Boolean.FALSE)
    );
  }

  @Override
  public List<LeaderboardEntry> getAllLeaderboardEntries(String leaderboardTechnicalName) {
    return Collections.emptyList();
  }

  @Override
  public Tuple<List<LeaderboardEntry>, java.util.Map<String, ?>> getLeaderboardEntriesWithMeta(String leaderboardTechnicalName, int count, int page) {
    return new Tuple<>(Collections.emptyList(), Collections.emptyMap());
  }

  @Override
  public List<LeaderboardEntry> getLeaderboardEntriesForPlayer(int playerId) {
    return Collections.emptyList();
  }

  private ModVersion mod() {
    return new ModVersion();
  }

  private ModReviewsSummary modReviewsSummary() {
    return new ModReviewsSummary();
  }

  @Override
  public List<com.faforever.client.api.dto.FeaturedMod> getFeaturedMods() {
    com.faforever.client.api.dto.FeaturedMod featuredMod = new com.faforever.client.api.dto.FeaturedMod();
    featuredMod.setDisplayName("Total Annihilation Forever");
    featuredMod.setTechnicalName("faf");
    featuredMod.setVisible(true);
    featuredMod.setDescription("Description");

    return Collections.singletonList(featuredMod);
  }

  @Override
  public List<com.faforever.client.api.dto.FeaturedMod> refreshFeaturedMods() {
    return getFeaturedMods();
  }

  @Override
  public List<com.faforever.client.api.dto.MapPool> getMapPools() {
    return Collections.emptyList();
  }

  @Override
  public List<LeaderboardRatingJournal> getRatingJournal(int playerId, int leaderboardId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.League> getLpLeagues() {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.LeagueSchedule> getLpSeasons(int leagueId) {
    return List.of();
  }

  @Override
  public int getLadderRank(int leagueId, int seasonId, int score) {
    return 0;
  }

  @Override
  public List<com.faforever.client.api.dto.LadderPoints> getLadderPointsForPlayer(int playerId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.LadderPoints> getLadderPointsForPlayersOnLeague(java.util.Collection<Integer> playerIds, int leagueId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.WagerMarket> getOpenWagerMarkets() {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.WagerMarket> getWagerMarketsForGame(int gameId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.WagerPosition> getWagerPositionsForPlayer(int playerId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.WagerTrade> getWagerTradesForMarket(long marketId, int count) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.WagerBotPnl> getBotPnl() {
    return List.of();
  }

  @Override
  public Tuple<List<com.faforever.client.api.dto.LadderPoints>, java.util.Map<String, ?>> getLadderPointsWithMeta(int leagueId, int seasonId, int count, int page) {
    return new Tuple<>(List.of(), java.util.Map.of());
  }

  @Override
  public List<com.faforever.client.api.dto.LadderPointsJournal> getLadderPointsJournal(int gameId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.LadderPointsJournal> getLadderPointsJournalForPlayer(int playerId, int leagueId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.GamePlayerMetrics> getGamePlayerMetrics(int gameId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.GameMedal> getGameMedals(int gameId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.PlayerMedalSummary> getPlayerMedalSummary(int playerId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.PlayerMedalSummary> getMedalSummaryForSeason(int seasonId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.PlayerFeaturedMedal> getFeaturedMedal(int playerId) {
    return List.of();
  }

  @Override
  public com.faforever.client.api.dto.PlayerFeaturedMedal createFeaturedMedal(
      com.faforever.client.api.dto.PlayerFeaturedMedal featuredMedal) {
    return featuredMedal;
  }

  @Override
  public void updateFeaturedMedal(String id, com.faforever.client.api.dto.PlayerFeaturedMedal featuredMedal) {
    // no-op
  }

  @Override
  public void deleteFeaturedMedal(String id) {
    // no-op
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getMapsByIdWithMeta(List<Integer> mapIdList, int count, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getMostPlayedMapsWithMeta(int count, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getHighestRatedMapsWithMeta(int count, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getNewestMapsWithMeta(int count, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public List<Game> getLastGamesOnMap(int playerId, String mapVersionId, int count) {
    return List.of();
  }

  @Override
  public void uploadMod(Path file, ByteCountListener listener) {
    // do nothing
  }

  @Override
  public void uploadMap(Path file, boolean isRanked, List<java.util.Map<String,String>> mapDetails, ByteCountListener listener) {
    // do nothing
  }

  @Override
  public void uploadGameLogs(Path file, String context, int id, ByteCountListener listener) {
    // do nothing
  }

  @Override
  public List<CoopMission> getCoopMissions() {
    return List.of();
  }

  @Override
  public ModVersion getModVersion(String uid) {
    return null;
  }

  @Override
  public List<FeaturedModFile> getFeaturedModFiles(FeaturedMod featuredMod, Integer version) {
    return List.of();
  }

  @Override
  public Tuple<List<Game>, java.util.Map<String, ?>> getNewestReplaysWithMeta(int count, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public Tuple<List<Game>, java.util.Map<String, ?>> getHighestRatedReplaysWithMeta(int count, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public Tuple<List<Game>, java.util.Map<String, ?>> findReplaysByQueryWithMeta(String query, int maxResults, int page, SortConfig sortConfig) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public List<MapVersion> findMapsByName(String mapDisplayName, int count, boolean includeHidden) { return List.of(); }

  @Override
  public Optional<MapVersion> findMapByTaDemoMapHash(String taDemoMapHash) { return Optional.empty(); }

  @Override
  public List<com.faforever.client.api.dto.Player> getPlayersByIds(Collection<Integer> playerIds) {
    return List.of();
  }

  @Override
  public Optional<Player> queryPlayerByName(String playerName) {
    return Optional.empty();
  }

  @Override
  public java.util.List<Player> findPlayersByLoginPrefix(String prefix, int limit) {
    return java.util.Collections.emptyList();
  }

  @Override
  public Tuple<java.util.List<Player>, java.util.Map<String, ?>> findPlayersByLoginPrefixWithMeta(String prefix, int count, int page) {
    return new Tuple<>(java.util.Collections.emptyList(), java.util.Collections.emptyMap());
  }

  @Override
  public java.util.List<com.faforever.client.api.dto.TournamentTeam> getTournamentTeams(int tournamentId) {
    return java.util.Collections.emptyList();
  }

  @Override
  public java.util.List<com.faforever.client.api.dto.TournamentTeamInvite> getPendingInvitesForPlayer(int playerId) {
    return java.util.Collections.emptyList();
  }

  @Override
  public GameReview createGameReview(GameReview review) {
    return null;
  }

  @Override
  public void updateGameReview(GameReview review) {

  }

  @Override
  public ModVersionReview createModVersionReview(ModVersionReview review) {
    return null;
  }

  @Override
  public void updateModVersionReview(ModVersionReview review) {

  }

  @Override
  public MapVersionReview createMapVersionReview(MapVersionReview review) {
    return null;
  }

  @Override
  public void updateMapVersionReview(MapVersionReview review) {

  }

  @Override
  public void deleteGameReview(String id) {

  }

  @Override
  public List<TutorialCategory> getTutorialCategories() {
    return List.of();
  }

  @Override
  public void updateReplay(String id, Game game) {

  }

  @Override
  public Optional<Clan> getClanByTag(String tag) {
    return Optional.empty();
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> findMapsByQueryWithMeta(SearchConfig searchConfig, int page, int count) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public Optional<MapVersion> findMapVersionById(String id) {
    return Optional.empty();
  }

  @Override
  public void deleteMapVersionReview(String id) {

  }

  @Override
  public void deleteModVersionReview(String id) {

  }

  @Override
  public Optional<Game> findReplayById(int id) {
    return Optional.empty();
  }

  @Override
  public Tuple<List<Mod>, java.util.Map<String, ?>> findModsByQueryWithMeta(SearchConfig query, int maxResults, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public List<MatchmakerQueueMapPool> getMatchmakerQueueMapPools() {
    return List.of();
  }

  @Override
  public List<MapPoolAssignment> getMatchmakerPoolMaps(int matchmakerQueueId, float rating) {
    return List.of();
  }

  @Override
  public List<Map> getAllRankedMaps() { return List.of(); }

  @Override
  public Optional<MatchmakerQueue> getMatchmakerQueue(String technicalName) {
    return Optional.empty();
  }

  @Override
  public List<MatchmakerQueue> getMatchmakerQueuesByMod(String modTechnicalName) { return List.of(); }

  @Override
  public List<Tournament> getAllTournaments() {
    return List.of();
  }

  @Override
  public Tournament getTournamentById(String id) {
    return null;
  }

  @Override
  public List<com.faforever.client.api.dto.PlayerTournamentSummary> getHallOfFame(Integer featuredModId) {
    return List.of();
  }

  @Override
  public List<com.faforever.client.api.dto.PlayerTournamentSummary> getPlayerTournamentSummary(int playerId) {
    return List.of();
  }

  @Override
  public List<Integer> getPlayerTournamentGameIds(int playerId, Integer featuredModId) {
    return List.of();
  }

  @Override
  public List<ModerationReport> getPlayerModerationReports(int playerId) {
    return null;
  }

  @Override
  public void postModerationReport(com.faforever.client.reporting.ModerationReport report) {
    // do nothing
  }

  @Override
  public String unsealDemo(String sealBase64, String dpidHex) {
    // No server in the offline profile, so a sealed demo simply cannot be recovered. Throwing
    // (rather than returning a bogus key) keeps the caller on its "still sealed" path, which
    // already explains the situation to the user.
    throw new UnsupportedOperationException("demo seal recovery needs a server connection");
  }

  @Override
  public Tuple<List<MapVersion>, java.util.Map<String, ?>> getOwnedMapsWithMeta(int playerId, int loadMoreCount, int page) {
    return new Tuple<>(List.of(), Collections.emptyMap());
  }

  @Override
  public void updateMapVersion(String id, MapVersion mapVersion) {
  }

  @Override
  public MeResult getOwnPlayer() {
    return null;
  }

  @Override
  public void changePassword(String username, String currentPasswordHash, String newPasswordHash) {

  }

  @Override
  public List<CoopResult> getCoopLeaderboard(String missionId, int numberOfPlayers) {
    return List.of();
  }
}
