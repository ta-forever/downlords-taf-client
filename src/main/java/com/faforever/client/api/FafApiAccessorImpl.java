package com.faforever.client.api;

import com.faforever.client.api.dto.AchievementDefinition;
import com.faforever.client.api.dto.Clan;
import com.faforever.client.api.dto.CoopMission;
import com.faforever.client.api.dto.CoopResult;
import com.faforever.client.api.dto.FeaturedModFile;
import com.faforever.client.api.dto.Game;
import com.faforever.client.api.dto.GameMedal;
import com.faforever.client.api.dto.GamePlayerMetrics;
import com.faforever.client.api.dto.GameReview;
import com.faforever.client.api.dto.GameReviewsSummary;
import com.faforever.client.api.dto.LadderPoints;
import com.faforever.client.api.dto.LadderPointsJournal;
import com.faforever.client.api.dto.League;
import com.faforever.client.api.dto.LeagueSchedule;
import com.faforever.client.api.dto.PlayerMedalSummary;
import com.faforever.client.api.dto.Leaderboard;
import com.faforever.client.api.dto.LeaderboardEntry;
import com.faforever.client.api.dto.LeaderboardRatingJournal;
import com.faforever.client.api.dto.Map;
import com.faforever.client.api.dto.MapPoolAssignment;
import com.faforever.client.api.dto.MapStatistics;
import com.faforever.client.api.dto.MapVersion;
import com.faforever.client.api.dto.MapVersionReview;
import com.faforever.client.api.dto.MatchmakerQueue;
import com.faforever.client.api.dto.MatchmakerQueueMapPool;
import com.faforever.client.api.dto.MeResult;
import com.faforever.client.api.dto.Mod;
import com.faforever.client.api.dto.ModVersion;
import com.faforever.client.api.dto.ModVersionReview;
import com.faforever.client.api.dto.ModerationReport;
import com.faforever.client.api.dto.Player;
import com.faforever.client.api.dto.PlayerAchievement;
import com.faforever.client.api.dto.PlayerEvent;
import com.faforever.client.api.dto.PlayerTournamentSummary;
import com.faforever.client.api.dto.Tournament;
import com.faforever.client.api.dto.TutorialCategory;
import com.faforever.client.config.CacheNames;
import com.faforever.client.config.ClientProperties;
import com.faforever.client.config.ClientProperties.Api;
import com.faforever.client.io.CountingFileSystemResource;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.user.event.LoggedOutEvent;
import com.faforever.client.user.event.LoginSuccessEvent;
import com.faforever.client.util.Tuple;
import com.faforever.client.vault.search.SearchController.SearchConfig;
import com.faforever.client.vault.search.SearchController.SortConfig;
import com.faforever.commons.io.ByteCountListener;
import com.github.jasminb.jsonapi.JSONAPIDocument;
import com.github.rutledgepaulv.qbuilders.builders.QBuilder;
import com.github.rutledgepaulv.qbuilders.conditions.Condition;
import com.github.rutledgepaulv.qbuilders.visitors.RSQLVisitor;
import com.google.common.collect.ImmutableMap;
import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.security.oauth2.client.OAuth2RestTemplate;
import org.springframework.security.oauth2.client.token.grant.password.ResourceOwnerPasswordResourceDetails;
import org.springframework.security.oauth2.common.AuthenticationScheme;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestOperations;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.io.Serializable;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map.Entry;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;

import static java.lang.String.format;

@Slf4j
@Component
@Profile("!offline")
@RequiredArgsConstructor
public class FafApiAccessorImpl implements FafApiAccessor, InitializingBean {

  private static final String REPLAY_ENDPOINT = "/data/game";
  private static final String MAP_ENDPOINT = "/data/map";
  private static final String MAP_VERSION_ENDPOINT = "/data/mapVersion";
  private static final String MAP_STATISTICS_ENDPOINT = "/data/mapStatistics";
  private static final String MOD_ENDPOINT = "/data/mod";
  private static final String MOD_VERSION_ENDPOINT = "/data/modVersion";
  private static final String ACHIEVEMENT_ENDPOINT = "/data/achievement";
  private static final String LEADERBOARD_ENDPOINT = "/data/leaderboard";
  private static final String LEADERBOARD_ENTRY_ENDPOINT = "/data/leaderboardRating";
  private static final String LP_LEAGUE_ENDPOINT = "/data/league";
  private static final String LP_SEASON_ENDPOINT = "/data/leagueSchedule";
  private static final String LADDER_POINTS_ENDPOINT = "/data/ladderPoints";
  private static final String LADDER_POINTS_JOURNAL_ENDPOINT = "/data/ladderPointsJournal";
  private static final String GAME_PLAYER_METRICS_ENDPOINT = "/data/gamePlayerMetrics";
  private static final String GAME_MEDAL_ENDPOINT = "/data/gameMedal";
  private static final String PLAYER_MEDAL_SUMMARY_ENDPOINT = "/data/playerMedalSummary";
  private static final String FEATURED_MEDAL_ENDPOINT = "/data/playerFeaturedMedal";
  private static final String LADDER_POINTS_INCLUDES = "player,league,league.leaderboard,season";
  private static final String WAGER_MARKET_ENDPOINT = "/data/wagerMarket";
  private static final String WAGER_POSITION_ENDPOINT = "/data/wagerPosition";
  private static final String WAGER_TRADE_ENDPOINT = "/data/wagerTrade";
  private static final String WAGER_BOT_PNL_ENDPOINT = "/data/wagerBotPnl";
  private static final String REPORT_ENDPOINT = "/data/moderationReport";
  private static final String TOURNAMENT_ENDPOINT = "/data/tournament";
  private static final String REPLAY_INCLUDES = "featuredMod,playerStats,host,playerStats.player,playerStats.ratingChanges,reviews," +
      "reviews.player,mapVersion,mapVersion.map,reviewsSummary,playerStats.ratingChanges.leaderboard," +
      "playerStats.gwGamePlayerStats,gwGameStats";
  // Full includes — for single-map detail views where individual reviews are shown
  private static final String MAP_VERSION_INCLUDES = "map,map.latestVersion,map.author,map.statistics," +
      "map.reviewsSummary,map.versions.reviews,map.versions.reviews.player";
  // Light includes — for list/browse views (vault, matchmaker) that only need card data
  private static final String MAP_LIST_INCLUDES = "latestVersion,author,statistics,reviewsSummary";
  private static final String MAP_VERSION_LIST_INCLUDES = "map,map.latestVersion,map.author,map.statistics,map.reviewsSummary";
  private static final String MAP_STATISTICS_LIST_INCLUDES = "map,map.statistics,map.latestVersion,map.author,map.reviewsSummary";
  private static final String MATCHMAKER_POOL_INCLUDES = "mapVersion,mapVersion.map,mapVersion.map.latestVersion," +
      "mapVersion.map.author,mapVersion.map.statistics,mapVersion.map.reviewsSummary";
  private static final String MOD_INCLUDES = "latestVersion,reviewsSummary,versions,versions.reviews," +
      "versions.reviews.player";
  private static final String LEADERBOARD_ENTRY_INCLUDES = "player,leaderboard";
  private static final String COOP_RESULT_INCLUDES = "game.playerStats.player";
  private static final String PLAYER_INCLUDES = "names";
  private static final String REPORT_INCLUDES = "reporter,lastModerator,reportedUsers,game";
  private static final String OAUTH_TOKEN_PATH = "/oauth/token";
  private static final String FILTER = "filter";
  private static final String SORT = "sort";
  private static final String INCLUDE = "include";
  private static final String NOT_HIDDEN = "latestVersion.hidden==\"false\"";


  private final EventBus eventBus;
  private final RestTemplateBuilder unconfiguredTemplateBuilder;
  private final ClientProperties clientProperties;
  private final JsonApiMessageConverter jsonApiMessageConverter;
  private final JsonApiErrorHandler jsonApiErrorHandler;
  private final HttpComponentsClientHttpRequestFactory requestFactory = new HttpComponentsClientHttpRequestFactory();

  private RestTemplateBuilder templateBuilder;
  private CountDownLatch authorizedLatch = new CountDownLatch(1);
  private RestOperations restOperations;
  private OAuth2RestTemplate restTemplate;

  private static String rsql(Condition<?> eq) {
    return eq.query(new RSQLVisitor());
  }

  private static <T extends QBuilder<T>> QBuilder<T> qBuilder() {
    return new QBuilder<>();
  }

  // Bound every API call so a stalled/half-open connection can never hang the caller
  // indefinitely. Without these the request factory defaults to an infinite timeout,
  // which has frozen the JavaFX Application Thread for the entire game when a preview
  // lookup ran on it while the network was saturated. Values are generous so slow-but-
  // progressing connections aren't cut off, but no call waits forever.
  private static final int CONNECT_TIMEOUT_MS = 10_000;
  private static final int CONNECTION_REQUEST_TIMEOUT_MS = 10_000;
  private static final int READ_TIMEOUT_MS = 30_000;

  @Override
  public void afterPropertiesSet() {
    eventBus.register(this);
    requestFactory.setConnectTimeout(CONNECT_TIMEOUT_MS);
    requestFactory.setConnectionRequestTimeout(CONNECTION_REQUEST_TIMEOUT_MS);
    requestFactory.setReadTimeout(READ_TIMEOUT_MS);
    templateBuilder = unconfiguredTemplateBuilder
        .requestFactory(() -> requestFactory)
        .additionalMessageConverters(jsonApiMessageConverter)
        .errorHandler(jsonApiErrorHandler);
  }

  @Subscribe
  public void onLoggedOutEvent(LoggedOutEvent event) {
    authorizedLatch = new CountDownLatch(1);
    restOperations = null;
  }

  @Subscribe
  public void onLoginSuccessEvent(LoginSuccessEvent event) {
    authorize(event.getUserId(), event.getUsername(), event.getPassword());
  }

  @Override
  public List<PlayerAchievement> getPlayerAchievements(int playerId) {
    return getAll("/data/playerAchievement", java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("player.id").eq(playerId))
    ));
  }

  @Override
  public List<PlayerEvent> getPlayerEvents(int playerId) {
    return getAll("/data/playerEvent", java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("player.id").eq(playerId))
    ));
  }

  @Override
  @Cacheable(value = CacheNames.ACHIEVEMENTS, sync = true)
  public List<AchievementDefinition> getAchievementDefinitions() {
    return getAll(ACHIEVEMENT_ENDPOINT, java.util.Map.of(
        SORT, "order"
    ));
  }

  @Override
  @Cacheable(value = CacheNames.ACHIEVEMENTS, sync = true)
  public AchievementDefinition getAchievementDefinition(String achievementId) {
    return getOne(ACHIEVEMENT_ENDPOINT + "/" + achievementId, AchievementDefinition.class);
  }

  @Override
  @Cacheable(value = CacheNames.MODS, sync = true)
  public List<Mod> getMods() {
    return getAll(MOD_ENDPOINT, java.util.Map.of(
        INCLUDE, MOD_INCLUDES));
  }

  @Override
  @Cacheable(value = CacheNames.FEATURED_MODS, sync = true)
  public List<com.faforever.client.api.dto.FeaturedMod> getFeaturedMods() {
    return fetchFeaturedMods();
  }

  // CachePut rather than evict-then-get: if the request fails, the cached list stays usable.
  @Override
  @CachePut(CacheNames.FEATURED_MODS)
  public List<com.faforever.client.api.dto.FeaturedMod> refreshFeaturedMods() {
    return fetchFeaturedMods();
  }

  private List<com.faforever.client.api.dto.FeaturedMod> fetchFeaturedMods() {
    return getMany("/data/featuredMod", 1000, java.util.Map.of(
        INCLUDE, "versions"));
  }

  public List<com.faforever.client.api.dto.MapPool> getMapPools() {
    return getMany("/data/mapPool", 1000, java.util.Map.of());
  }

  @Override
  @Cacheable(value = CacheNames.LEADERBOARD, sync = true)
  public List<Leaderboard> getLeaderboards() {
    return getAll(LEADERBOARD_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().bool("leaderboardHidden").isFalse())));
  }

  @Override
  public List<LeaderboardEntry> getLeaderboardEntriesForPlayer(int playerId) {
    return getAll(LEADERBOARD_ENTRY_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder()
            .intNum("player.id").eq(playerId)),
        INCLUDE, LEADERBOARD_ENTRY_INCLUDES,
        SORT, "-rating"));
  }

  @Override
  @Cacheable(value = CacheNames.LEADERBOARD, sync = true)
  public List<LeaderboardEntry> getAllLeaderboardEntries(String leaderboardTechnicalName) {
    List<LeaderboardEntry> allResults = getAll(LEADERBOARD_ENTRY_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().string("leaderboard.technicalName").eq(leaderboardTechnicalName)),
        INCLUDE, LEADERBOARD_ENTRY_INCLUDES,
        SORT, "-rating"));

    OffsetDateTime tCutOff = OffsetDateTime.now(ZoneOffset.UTC).minusMonths(1);
    List<LeaderboardEntry> recentResults = allResults.stream()
        .filter(le -> le.getUpdateTime().compareTo(tCutOff) >= 0)
        .collect(Collectors.toList());

    if (recentResults.size() >= 10) {
      return recentResults;
    }

    return allResults.stream()
        .sorted((a,b) -> b.getUpdateTime().compareTo(a.getUpdateTime()))
        .limit(10)
        .sorted((a,b) -> b.getRating().compareTo(a.getRating()))
        .collect(Collectors.toList());
  }

  @Override
  @Cacheable(value = CacheNames.LEADERBOARD, sync = true)
  public Tuple<List<LeaderboardEntry>, java.util.Map<String, ?>> getLeaderboardEntriesWithMeta(String leaderboardId, int count, int page) {
    JSONAPIDocument<List<LeaderboardEntry>> jsonApiDoc = getPageWithMeta(LEADERBOARD_ENTRY_ENDPOINT, count, page, ImmutableMap.of(
        INCLUDE, LEADERBOARD_ENTRY_INCLUDES,
        SORT, "-rating"));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  @Cacheable(value = CacheNames.RATING_HISTORY, sync = true)
  public List<LeaderboardRatingJournal> getRatingJournal(int playerId, int leaderboardId) {
    return getAll("/data/leaderboardRatingJournal", java.util.Map.of(
        FILTER, rsql(qBuilder()
            .intNum("gamePlayerStats.player.id").eq(playerId)
            .and()
            .intNum("leaderboard.id").eq(leaderboardId)),
        INCLUDE, "gamePlayerStats"));
  }

  // --- Ladder Points (LADDER_POINTS_DESIGN.md) -------------------------------

  @Override
  public List<League> getLpLeagues() {
    // All leagues are LP leagues (one per rated board); the legacy FAF leagues feature is unused.
    return getAll(LP_LEAGUE_ENDPOINT, java.util.Map.of(INCLUDE, "leaderboard"));
  }

  @Override
  public List<LeagueSchedule> getLpSeasons(int leagueId) {
    return getAll(LP_SEASON_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("league.id").eq(leagueId)),
        INCLUDE, "league",
        SORT, "-timeframeFrom"));
  }

  @Override
  @SuppressWarnings("unchecked")
  public int getLadderRank(int leagueId, int seasonId, int score) {
    // rank = 1 + count of players on this board/season scoring strictly higher (a 1-row page,
    // read off the page[totals] meta), giving standard competition ranking.
    JSONAPIDocument<List<LadderPoints>> doc = getPageWithMeta(LADDER_POINTS_ENDPOINT, 1, 1, ImmutableMap.of(
        FILTER, rsql(qBuilder().intNum("league.id").eq(leagueId).and().intNum("season.id").eq(seasonId)
            .and().intNum("score").gt(score))));
    Object pageMeta = doc.getMeta() == null ? null : doc.getMeta().get("page");
    if (pageMeta instanceof java.util.Map<?, ?> map && map.get("totalRecords") instanceof Number higher) {
      return higher.intValue() + 1;
    }
    return 0;  // unknown
  }

  @Override
  public List<LadderPoints> getLadderPointsForPlayer(int playerId) {
    return getAll(LADDER_POINTS_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("player.id").eq(playerId)),
        INCLUDE, LADDER_POINTS_INCLUDES));
  }

  @Override
  public List<LadderPoints> getLadderPointsForPlayersOnLeague(Collection<Integer> playerIds, int leagueId) {
    if (playerIds.isEmpty()) {
      return List.of();
    }
    List<String> ids = playerIds.stream().map(String::valueOf).collect(Collectors.toList());
    return getAll(LADDER_POINTS_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("league.id").eq(leagueId).and().string("player.id").in(ids)),
        INCLUDE, LADDER_POINTS_INCLUDES));
  }

  @Override
  public Tuple<List<LadderPoints>, java.util.Map<String, ?>> getLadderPointsWithMeta(int leagueId, int seasonId, int count, int page) {
    JSONAPIDocument<List<LadderPoints>> jsonApiDoc = getPageWithMeta(LADDER_POINTS_ENDPOINT, count, page, ImmutableMap.of(
        FILTER, rsql(qBuilder().intNum("league.id").eq(leagueId).and().intNum("season.id").eq(seasonId)),
        INCLUDE, LADDER_POINTS_INCLUDES,
        SORT, "-score"));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public List<LadderPointsJournal> getLadderPointsJournal(int gameId) {
    return getAll(LADDER_POINTS_JOURNAL_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("gameId").eq(gameId)),
        INCLUDE, "player,league,league.leaderboard"));
  }

  @Override
  public List<LadderPointsJournal> getLadderPointsJournalForPlayer(int playerId, int leagueId) {
    return getAll(LADDER_POINTS_JOURNAL_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("player.id").eq(playerId).and().intNum("league.id").eq(leagueId)),
        SORT, "createTime",
        INCLUDE, "player,league"));
  }

  // --- live-game wagering (read-only; wager_service/WAGER_DESIGN.md §11) ---

  @Override
  public List<com.faforever.client.api.dto.WagerMarket> getOpenWagerMarkets() {
    return getAll(WAGER_MARKET_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().string("status").in("OPEN", "CLOSED")),
        INCLUDE, "outcomes",
        SORT, "-openedAt"));
  }

  @Override
  public List<com.faforever.client.api.dto.WagerMarket> getWagerMarketsForGame(int gameId) {
    return getAll(WAGER_MARKET_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("gameId").eq(gameId)),
        INCLUDE, "outcomes"));
  }

  @Override
  public List<com.faforever.client.api.dto.WagerPosition> getWagerPositionsForPlayer(int playerId) {
    return getAll(WAGER_POSITION_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("userId").eq(playerId)),
        INCLUDE, "outcome,outcome.market"));
  }

  @Override
  public List<com.faforever.client.api.dto.WagerTrade> getWagerTradesForMarket(long marketId, int count) {
    return getPage(WAGER_TRADE_ENDPOINT, count, 1, java.util.Map.of(
        FILTER, rsql(qBuilder().string("market.id").eq(String.valueOf(marketId))),
        SORT, "createdAt"));
  }

  @Override
  public List<com.faforever.client.api.dto.WagerBotPnl> getBotPnl() {
    return getAll(WAGER_BOT_PNL_ENDPOINT, java.util.Map.of(SORT, "-pnlLp"));
  }

  @Override
  public List<GamePlayerMetrics> getGamePlayerMetrics(int gameId) {
    return getAll(GAME_PLAYER_METRICS_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("gameId").eq(gameId)),
        INCLUDE, "player,leaderboard"));
  }

  @Override
  public List<GameMedal> getGameMedals(int gameId) {
    return getAll(GAME_MEDAL_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("gameId").eq(gameId)),
        INCLUDE, "player"));
  }

  @Override
  public List<PlayerMedalSummary> getPlayerMedalSummary(int playerId) {
    return getAll(PLAYER_MEDAL_SUMMARY_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("player.id").eq(playerId))));
  }

  @Override
  public List<PlayerMedalSummary> getMedalSummaryForSeason(int seasonId) {
    // season == league_schedule.id is globally unique, so it pins one board's season by itself.
    return getAll(PLAYER_MEDAL_SUMMARY_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("season").eq(seasonId)),
        INCLUDE, "player"));
  }

  @Override
  public List<com.faforever.client.api.dto.PlayerFeaturedMedal> getFeaturedMedal(int playerId) {
    return getAll(FEATURED_MEDAL_ENDPOINT, java.util.Map.of(
        FILTER, rsql(qBuilder().intNum("player.id").eq(playerId)),
        INCLUDE, "player"));
  }

  @Override
  public com.faforever.client.api.dto.PlayerFeaturedMedal createFeaturedMedal(
      com.faforever.client.api.dto.PlayerFeaturedMedal featuredMedal) {
    return post(FEATURED_MEDAL_ENDPOINT, featuredMedal, com.faforever.client.api.dto.PlayerFeaturedMedal.class);
  }

  @Override
  public void updateFeaturedMedal(String id, com.faforever.client.api.dto.PlayerFeaturedMedal featuredMedal) {
    patch(FEATURED_MEDAL_ENDPOINT + "/" + id, featuredMedal, Void.class);
  }

  @Override
  public void deleteFeaturedMedal(String id) {
    delete(FEATURED_MEDAL_ENDPOINT + "/" + id);
  }

  @Override
  @Cacheable(value = CacheNames.MAPS, sync = true)
  public Tuple<List<Map>, java.util.Map<String, ?>> getMostPlayedMapsWithMeta(int count, int page) {
    JSONAPIDocument<List<MapStatistics>> jsonApiDoc = getPageWithMeta(MAP_STATISTICS_ENDPOINT, count, page, java.util.Map.of(
        INCLUDE, MAP_STATISTICS_LIST_INCLUDES,
        SORT, "-plays"));
    return new Tuple<>(jsonApiDoc.get().stream().map(MapStatistics::getMap).collect(Collectors.toList()), jsonApiDoc.getMeta());
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getHighestRatedMapsWithMeta(int count, int page) {
    JSONAPIDocument<List<MapStatistics>> jsonApiDoc = getPageWithMeta(MAP_STATISTICS_ENDPOINT, count, page, java.util.Map.of(
        INCLUDE, MAP_STATISTICS_LIST_INCLUDES,
        SORT, "-map.reviewsSummary.lowerBound"));
    return new Tuple<>(jsonApiDoc.get().stream().map(MapStatistics::getMap).collect(Collectors.toList()), jsonApiDoc.getMeta());
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getNewestMapsWithMeta(int count, int page) {
    JSONAPIDocument<List<Map>> jsonApiDoc = getPageWithMeta(MAP_ENDPOINT, count, page, java.util.Map.of(
        INCLUDE, MAP_LIST_INCLUDES,
        SORT, "-updateTime",
        FILTER, NOT_HIDDEN
    ));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> getMapsByIdWithMeta(List<Integer> mapIdList, int count, int page) {
    String filterCriteria = mapIdList.stream()
        .map(Object::toString)
        .collect(Collectors.joining(",", "latestVersion.map.id=in=(", ")"));

    JSONAPIDocument<List<Map>> jsonApiDoc = getPageWithMeta(MAP_ENDPOINT, count, page, java.util.Map.of(
        INCLUDE, MAP_LIST_INCLUDES,
        SORT, "-updateTime",
        FILTER, filterCriteria
    ));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public List<Game> getLastGamesOnMap(int playerId, String mapVersionId, int count) {
    return getMany(REPLAY_ENDPOINT, count, java.util.Map.of(
        FILTER, rsql(qBuilder()
            .string("mapVersion.id").eq(mapVersionId)
            .and()
            .intNum("playerStats.player.id").eq(playerId)),
        INCLUDE, REPLAY_INCLUDES,
        SORT, "-endTime"
    ));
  }

  @Override
  public void uploadMod(Path file, ByteCountListener listener) {
    MultiValueMap<String, Object> multipartContent = createFileMultipart(file, listener);
    post("/mods/upload", multipartContent, false);
  }

  @Override
  public void uploadMap(Path file, boolean isRanked, List<java.util.Map<String,String>> mapDetails, ByteCountListener listener) {
    MultiValueMap<String, Object> multipartContent = createFileMultipart(file, listener);
    multipartContent.add("metadata", java.util.Map.of("isRanked", isRanked, "mapDetails", mapDetails));
    post("/maps/upload", multipartContent, false);
  }

  @Override
  public void uploadGameLogs(Path file, String context, int id, ByteCountListener listener) {
    MultiValueMap<String, Object> multipartContent = createFileMultipart(file, listener);
    multipartContent.add("metadata", java.util.Map.of("context", context, "id", id));
    post("/game/logs_upload", multipartContent, false);
  }

  @Override
  public void changePassword(String username, String currentPasswordHash, String newPasswordHash) {
    // The API reads form fields here and answers 400 to JSON
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("currentPassword", currentPasswordHash);
    form.add("newPassword", newPasswordHash);

    post("/users/changePassword", form, true);
  }

  @Override
  public ModVersion getModVersion(String uid) {
    return (ModVersion) getMany(MOD_VERSION_ENDPOINT, 1,
        java.util.Map.of(FILTER, rsql(qBuilder().string("uid").eq(uid)), INCLUDE, "mod,mod.latestVersion,mod.versions,mod.uploader")
    ).get(0);
  }

  @Override
  @Cacheable(value = CacheNames.FEATURED_MOD_FILES, sync = true)
  public List<FeaturedModFile> getFeaturedModFiles(FeaturedMod featuredMod, Integer version) {
    String endpoint = format("/featuredMods/%s/files/%s", featuredMod.getId(),
        Optional.ofNullable(version).map(String::valueOf).orElse("latest"));
    return getMany(endpoint, 10_000, java.util.Map.of());
  }

  @Override
  public Tuple<List<Game>, java.util.Map<String, ?>> getNewestReplaysWithMeta(int count, int page) {
    JSONAPIDocument<List<Game>> jsonApiDoc = getPageWithMeta(REPLAY_ENDPOINT, count, page, java.util.Map.of(
        SORT, "-endTime",
        INCLUDE, REPLAY_INCLUDES,
        FILTER, "endTime=isnull=false"
    ));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public Tuple<List<Game>, java.util.Map<String, ?>> getHighestRatedReplaysWithMeta(int count, int page) {
    JSONAPIDocument<List<GameReviewsSummary>> pageWithPageCount = getPageWithMeta("/data/gameReviewsSummary", count, page, java.util.Map.of(
        SORT, "-lowerBound",
        // TODO this was done in a rush, check what is actually needed
        INCLUDE, "game,game.featuredMod,game.playerStats,game.playerStats.player,game.playerStats.ratingChanges,game.reviews,game.reviews.player," +
            "game.mapVersion,game.mapVersion.map,game.playerStats.ratingChanges.leaderboard",
        FILTER, "game.endTime=isnull=false"
    ));
    return new Tuple<>(pageWithPageCount.get().stream()
        .map(GameReviewsSummary::getGame)
        .collect(Collectors.toList()),
        pageWithPageCount.getMeta());
  }

  @Override
  public Tuple<List<Game>, java.util.Map<String, ?>> findReplaysByQueryWithMeta(String query, int maxResults, int page, SortConfig sortConfig) {
    JSONAPIDocument<List<Game>> jsonApiDoc = getPageWithMeta(REPLAY_ENDPOINT, maxResults, page, java.util.Map.of(
        FILTER, "(" + query.replace("=ex=", "=isnull=").replaceAll("!=\"__NOTNULL__\"", "=isnull=false") + ");endTime=isnull=false",
        INCLUDE, REPLAY_INCLUDES,
        SORT, sortConfig.toQuery()
    ));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  @Cacheable(value = CacheNames.TADEMO_MAP_HASH, sync = true)
  public Optional<MapVersion> findMapByTaDemoMapHash(String taDemoMapHash) {
    List<MapVersion> maps = getMany(MAP_VERSION_ENDPOINT, 1, java.util.Map.of(
        FILTER, rsql(qBuilder().string("taHash").eq(taDemoMapHash)),
        INCLUDE, MAP_VERSION_INCLUDES));
    if (maps.isEmpty()) {
      return Optional.empty();
    }
    return Optional.ofNullable(maps.get(0));
  }

  @Override
  public List<MapVersion> findMapsByName(String mapDisplayName, int count, boolean includeHidden) {
    Condition<?> builder = qBuilder()
        .string("map.displayName").eq(mapDisplayName);
    if (!includeHidden) {
      builder = builder.and().string("map.latestVersion.hidden").eq("false");
    }
    String queryFilter = rsql(builder);
    List<MapVersion> maps = getMany(MAP_VERSION_ENDPOINT, count, java.util.Map.of(
        FILTER, queryFilter,
        INCLUDE, MAP_VERSION_INCLUDES
    ));
    return maps;
  }

  @Override
  @Cacheable(value = CacheNames.PLAYERS_BY_ID, sync = true)
  public List<Player> getPlayersByIds(Collection<Integer> playerIds) {
    List<String> ids = playerIds.stream().map(String::valueOf).collect(Collectors.toList());

    return getMany("/data/player", playerIds.size(), java.util.Map.of(
        INCLUDE, PLAYER_INCLUDES,
        FILTER, rsql(qBuilder().string("id").in(ids))));
  }

  @Override
  public Optional<Player> queryPlayerByName(String playerName) {
    List<Player> players = getAll("/data/player", java.util.Map.of(
        INCLUDE, PLAYER_INCLUDES,
        FILTER, rsql(qBuilder().string("login").eq(playerName))));
    if (players.size() == 1) {
      return Optional.of(players.get(0));
    } else {
      return Optional.empty();
    }
  }

  @Override
  public List<Player> findPlayersByLoginPrefix(String prefix, int limit) {
    if (prefix == null || prefix.isBlank()) {
      return java.util.Collections.emptyList();
    }
    // Elide RSQL: trailing `*` is the SQL LIKE wildcard. We sort by login
    // so the popup is alphabetical, and we use a single page to bound the
    // request — limit defaults to ~10 from the caller.
    return getMany("/data/player", limit, java.util.Map.of(
        FILTER, rsql(qBuilder().string("login").eq(prefix + "*")),
        SORT, "login"));
  }

  @Override
  public Tuple<List<Player>, java.util.Map<String, ?>> findPlayersByLoginPrefixWithMeta(String prefix, int count, int page) {
    java.util.Map<String, Serializable> params = new HashMap<>();
    params.put(SORT, "login");
    if (prefix != null && !prefix.isBlank()) {
      // Logins are letters, digits, '_' and '-'; dropping anything else keeps the typed text from
      // adding RSQL syntax or wildcards of its own.
      String safePrefix = prefix.replaceAll("[^A-Za-z0-9_-]", "");
      if (safePrefix.isEmpty()) {
        return new Tuple<>(Collections.emptyList(), Collections.emptyMap());
      }
      params.put(FILTER, rsql(qBuilder().string("login").eq(safePrefix + "*")));
    }
    JSONAPIDocument<List<Player>> jsonApiDoc = getPageWithMeta("/data/player", count, page, params);
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public List<com.faforever.client.api.dto.TournamentTeam> getTournamentTeams(int tournamentId) {
    return getAll("/data/tournamentTeam", java.util.Map.of(
        FILTER, rsql(qBuilder().string("tournament.id").eq(String.valueOf(tournamentId))),
        INCLUDE, "captain,members,members.player"));
  }

  @Override
  public List<com.faforever.client.api.dto.TournamentTeamInvite> getPendingInvitesForPlayer(int playerId) {
    return getAll("/data/tournamentTeamInvite", java.util.Map.of(
        FILTER, rsql(qBuilder().string("invitee.id").eq(String.valueOf(playerId))
            .and().string("state").eq("pending")),
        INCLUDE, "team,inviter"));
  }

  @Override
  public MeResult getOwnPlayer() {
    return getOne("/me", MeResult.class);
  }

  @Override
  public GameReview createGameReview(GameReview review) {
    return post(REPLAY_ENDPOINT + "/" + review.getGame().getId() + "/reviews", review, GameReview.class);
  }

  @Override
  public void updateGameReview(GameReview review) {
    patch("/data/gameReview/" + review.getId(), review, Void.class);
  }

  @Override
  public ModVersionReview createModVersionReview(ModVersionReview review) {
    return post("/data/modVersion/" + review.getModVersion().getId() + "/reviews", review, ModVersionReview.class);
  }

  @Override
  public void updateModVersionReview(ModVersionReview review) {
    patch("/data/modVersionReview/" + review.getId(), review, Void.class);
  }

  @Override
  public MapVersionReview createMapVersionReview(MapVersionReview review) {
    return post(MAP_VERSION_ENDPOINT + "/" + review.getMapVersion().getId() + "/reviews", review, MapVersionReview.class);
  }

  @Override
  public void updateMapVersionReview(MapVersionReview review) {
    patch("/data/mapVersionReview/" + review.getId(), review, Void.class);
  }

  @Override
  public void deleteGameReview(String id) {
    delete("/data/gameReview/" + id);
  }

  @Override
  public void deleteMapVersionReview(String id) {
    delete("/data/mapVersionReview/" + id);
  }

  @Override
  public Tuple<List<Mod>, java.util.Map<String, ?>> findModsByQueryWithMeta(SearchConfig searchConfig, int count, int page) {
    MultiValueMap<String, String> parameterMap = new LinkedMultiValueMap<>();
    if (searchConfig.hasQuery()) {
      parameterMap.add(FILTER, searchConfig.getSearchQuery() + ";" + NOT_HIDDEN);
    }
    parameterMap.add(INCLUDE, MOD_INCLUDES);
    parameterMap.add(SORT, searchConfig.getSortConfig().toQuery());
    JSONAPIDocument<List<Mod>> jsonApiDoc = getPageWithMeta(MOD_ENDPOINT, count, page, parameterMap);
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public void deleteModVersionReview(String id) {
    delete("/data/modVersionReview/" + id);
  }

  @Override
  public Optional<Game> findReplayById(int id) {
    try {
      return Optional.of(getOne(REPLAY_ENDPOINT + "/" + id, Game.class, java.util.Map.of(INCLUDE, REPLAY_INCLUDES)));
    } catch (HttpClientErrorException.NotFound e) {
      return Optional.empty();
    }
  }

  @SneakyThrows
  @Override
  @Cacheable(value = CacheNames.MATCHMAKER_QUEUE_MAP_POOLS, sync = true)
  public List<MatchmakerQueueMapPool> getMatchmakerQueueMapPools() {
    QBuilder qBuilder = new QBuilder<>();
    List<Condition<?>> conditions = new ArrayList<>();
    return getAll("/data/matchmakerQueueMapPool", java.util.Map.of(
        INCLUDE, "matchmakerQueue,matchmakerQueue.featuredMod,matchmakerQueue.leaderboard,mapPool,mapPool.mapPoolAssignments,mapPool.mapPoolAssignments.mapVersion,mapPool.mapPoolAssignments.mapVersion.map"));
  }

  @SneakyThrows
  @Override
  @Cacheable(value = CacheNames.MATCHMAKER_POOLS, sync = true)
  public List<MapPoolAssignment> getMatchmakerPoolMaps(int matchmakerQueueId, float rating) {
    QBuilder qBuilder = new QBuilder<>();
    List<Condition<?>> conditions = new ArrayList<>();
    conditions.add(qBuilder().string("mapPool.matchmakerQueueMapPool.matchmakerQueue.id").eq(String.valueOf(matchmakerQueueId)));
    conditions.add(qBuilder().floatNum("mapPool.matchmakerQueueMapPool.minRating").lte(rating).or()
        .floatNum("mapPool.matchmakerQueueMapPool.minRating").ne(null));
    return getAll("/data/mapPoolAssignment", java.util.Map.of(
        INCLUDE, MATCHMAKER_POOL_INCLUDES,
        FILTER, rsql(qBuilder.and(conditions)).replace("ex", "isnull"),
        SORT, "mapVersion.width,mapVersion.map.displayName"));
  }

  @SneakyThrows
  @Override
  @Cacheable(value = CacheNames.ALL_RANKED_MAPS, sync = true)
  public List<Map> getAllRankedMaps() {
    QBuilder qBuilder = new QBuilder<>();
    List<Condition<?>> conditions = new ArrayList<>();
    conditions.add(qBuilder().bool("latestVersion.ranked").isTrue());
    conditions.add(qBuilder().bool("latestVersion.hidden").isFalse());
    return getAll("/data/map", java.util.Map.of(
        INCLUDE, "latestVersion",
        FILTER, rsql(qBuilder.and(conditions))
    ));
  }

  @Override
  @Cacheable(value = CacheNames.MATCHMAKER_QUEUES, sync = true)
  public Optional<MatchmakerQueue> getMatchmakerQueue(String technicalName) {
    List<MatchmakerQueue> queue = getAll("/data/matchmakerQueue", java.util.Map.of(
        INCLUDE, "leaderboard,featuredMod",
        FILTER, rsql(qBuilder().string("technicalName").eq(technicalName))));
    if (queue.isEmpty()) {
      return Optional.empty();
    }
    return Optional.ofNullable(queue.get(0));
  }

  @Override
  @Cacheable(value = CacheNames.MATCHMAKER_QUEUES_BY_MOD, sync = true)
  public List<MatchmakerQueue> getMatchmakerQueuesByMod(String modTechnicalName) {
    return getAll("/data/matchmakerQueue", java.util.Map.of(
        INCLUDE, "leaderboard,featuredMod",
        FILTER, rsql(qBuilder().string("featuredMod.technicalName").eq(modTechnicalName))));
  }

  @Override
  public List<TutorialCategory> getTutorialCategories() {
    return getAll("/data/tutorialCategory",
        java.util.Map.of(INCLUDE, "tutorials,tutorials.mapVersion.map,tutorials.mapVersion.map.latestVersion," +
            "tutorials.mapVersion.map.author,tutorials.mapVersion.map.statistics"));
  }

  @Override
  public Tuple<List<MapVersion>, java.util.Map<String, ?>> getOwnedMapsWithMeta(int playerId, int loadMoreCount, int page) {
    JSONAPIDocument<List<MapVersion>> jsonApiDoc = getPageWithMeta(MAP_VERSION_ENDPOINT, loadMoreCount, page, java.util.Map.of(
        INCLUDE, MAP_VERSION_LIST_INCLUDES,
        FILTER, rsql(qBuilder().string("map.author.id").eq(String.valueOf(playerId)))
    ));
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public void updateMapVersion(String id, MapVersion mapVersion) {
    patch(format("/data/mapVersion/%s", id), mapVersion, Void.class);
  }

  @Override
  public void updateReplay(String id, Game game) {
    patch(format("/data/game/%s", id), game, Void.class);
  }

  @Override
  @Cacheable(value = CacheNames.CLAN, sync = true)
  public Optional<Clan> getClanByTag(String tag) {
    List<Clan> clans = getMany("/data/clan", 1, java.util.Map.of(
        INCLUDE, "leader,founder,memberships,memberships.player",
        FILTER, rsql(qBuilder().string("tag").eq(tag))
    ));
    if (clans.isEmpty()) {
      return Optional.empty();
    }
    return Optional.ofNullable(clans.get(0));
  }

  @Override
  public Tuple<List<Map>, java.util.Map<String, ?>> findMapsByQueryWithMeta(SearchConfig searchConfig, int count, int page) {
    MultiValueMap<String, String> parameterMap = new LinkedMultiValueMap<>();
    if (searchConfig.hasQuery()) {
      parameterMap.add(FILTER, searchConfig.getSearchQuery() + ";" + NOT_HIDDEN);
    }
    parameterMap.add(INCLUDE, MAP_LIST_INCLUDES);
    parameterMap.add(SORT, searchConfig.getSortConfig().toQuery());
    JSONAPIDocument<List<Map>> jsonApiDoc = getPageWithMeta(MAP_ENDPOINT, count, page, parameterMap);
    return new Tuple<>(jsonApiDoc.get(), jsonApiDoc.getMeta());
  }

  @Override
  public Optional<MapVersion> findMapVersionById(String id) {
    // FIXME: that is not gonna work this way
    //FIXME: filter hidden maps
    return Optional.ofNullable(getOne(MAP_ENDPOINT + "/" + id, MapVersion.class));
  }

  @Override
  @Cacheable(value = CacheNames.COOP_MAPS, sync = true)
  public List<CoopMission> getCoopMissions() {
    return getAll("/data/coopMission");
  }

  @Override
  @Cacheable(value = CacheNames.COOP_LEADERBOARD, sync = true)
  public List<CoopResult> getCoopLeaderboard(String missionId, int numberOfPlayers) {
    Condition<?> filterCondition = qBuilder().string("mission").eq(missionId);

    if (numberOfPlayers > 0) {
      filterCondition = filterCondition.and().intNum("playerCount").eq(numberOfPlayers);
    }

    return getMany("/data/coopResult", 1000, java.util.Map.of(
        FILTER, rsql(filterCondition),
        INCLUDE, COOP_RESULT_INCLUDES,
        SORT, "duration"
    ));
  }

  // Light list query — only the toOne relationships needed by the list cell
  // and the mod/format filter dropdown. The bracket, participants, planned
  // maps, placements, standings, and prize avatars are loaded on demand by
  // getTournamentById() when a row is selected.
  //
  // Previously included winnerAvatar/secondPlaceAvatar/thirdPlaceAvatar here,
  // which was a major perf trap: the Avatar entity has a @OneToMany back-ref
  // to AvatarAssignment, and the standard winner/second-place medals have
  // thousands of assignments (every player who ever placed). Elide serialises
  // that whole relationship array into every tournament-list response (18
  // tournaments × 2-3 shared avatars × 3k assignment ids ≈ 300 KB / 5 s).
  // Detail view keeps them because it only fetches one tournament at a time.
  private static final String TOURNAMENT_LIST_INCLUDES =
      "featuredMod,leaderboard,mapPool";
  // Full graph — for the detail pane (bracket, planned maps, standings, placements).
  private static final String TOURNAMENT_DETAIL_INCLUDES =
      "participants,participants.player," +
      "matches,matches.player1,matches.player2,matches.winner," +
      "matches.team1,matches.team2,matches.winnerTeam," +
      "matches.plannedMaps,matches.plannedMaps.mapVersion,matches.plannedMaps.mapVersion.map," +
      "matches.games," +
      "teams,teams.members,teams.members.player," +
      "featuredMod,leaderboard,mapPool,singleMapVersion,singleMapVersion.map," +
      "winnerAvatar,secondPlaceAvatar,thirdPlaceAvatar," +
      "placements,placements.player," +
      "standings,standings.player";

  @Override
  public List<Tournament> getAllTournaments() {
    return getAll(TOURNAMENT_ENDPOINT, java.util.Map.of(
        INCLUDE, TOURNAMENT_LIST_INCLUDES,
        SORT, "-createdAt"));
  }

  @Override
  public Tournament getTournamentById(String id) {
    return getOne(TOURNAMENT_ENDPOINT + "/" + id, Tournament.class,
        java.util.Map.of(INCLUDE, TOURNAMENT_DETAIL_INCLUDES));
  }

  // Hall of Fame summary endpoint — sourced from the player_tournament_summary
  // SQL view via Elide. The "all mods" rollup rows have featured_mod_id IS NULL
  // (filter `featuredMod=isnull=true`); per-mod rows are filtered by mod id.
  // We always include `player` so the table can render the login without a
  // second round trip per row.
  private static final String HALL_OF_FAME_ENDPOINT = "/data/playerTournamentSummary";
  private static final String HALL_OF_FAME_INCLUDES = "player";

  @Override
  public List<PlayerTournamentSummary> getHallOfFame(Integer featuredModId) {
    String filter = featuredModId == null
        ? "featuredMod=isnull=true"
        : "featuredMod.id==" + featuredModId;
    return getAll(HALL_OF_FAME_ENDPOINT, java.util.Map.of(
        INCLUDE, HALL_OF_FAME_INCLUDES,
        FILTER, filter));
  }

  @Override
  public List<PlayerTournamentSummary> getPlayerTournamentSummary(int playerId) {
    return getAll(HALL_OF_FAME_ENDPOINT, java.util.Map.of(
        INCLUDE, HALL_OF_FAME_INCLUDES + ",featuredMod",
        FILTER, "player.id==" + playerId));
  }

  @Override
  public List<Integer> getPlayerTournamentGameIds(int playerId, Integer featuredModId) {
    // The /tournaments/playerGameIds endpoint returns a JSON:API document
    // where each Resource has just an id (the game id). We don't need a DTO
    // for it — we just parse the ids out as ints.
    String url = "/tournaments/playerGameIds?playerId=" + playerId
        + (featuredModId != null ? "&featuredModId=" + featuredModId : "");
    try {
      authorizedLatch.await();
      String response = restOperations.getForObject(url, String.class);
      if (response == null || response.isBlank()) {
        return List.of();
      }
      com.fasterxml.jackson.databind.JsonNode root =
          new com.fasterxml.jackson.databind.ObjectMapper().readTree(response);
      com.fasterxml.jackson.databind.JsonNode data = root.get("data");
      if (data == null || !data.isArray()) {
        return List.of();
      }
      List<Integer> ids = new ArrayList<>(data.size());
      for (com.fasterxml.jackson.databind.JsonNode node : data) {
        com.fasterxml.jackson.databind.JsonNode idNode = node.get("id");
        if (idNode != null) {
          try {
            ids.add(Integer.parseInt(idNode.asText()));
          } catch (NumberFormatException ignored) {}
        }
      }
      return ids;
    } catch (Exception e) {
      log.warn("Failed to fetch tournament game ids for player {} mod {}", playerId, featuredModId, e);
      return List.of();
    }
  }

  @Override
  public List<ModerationReport> getPlayerModerationReports(int playerId) {
    return getAllNoPaging(REPORT_ENDPOINT, java.util.Map.of(
        INCLUDE, REPORT_INCLUDES,
        FILTER, rsql(qBuilder().intNum("reporter.id").eq(playerId))));
  }

  @Override
  public void postModerationReport(com.faforever.client.reporting.ModerationReport report) {
    List<java.util.Map<String, String>> reportedUsers = new ArrayList<>();
    report.getReportedUsers().forEach(player -> reportedUsers.add(java.util.Map.of("type", "player", "id", String.valueOf(player.getId()))));
    java.util.Map<String, Object> relationships = new HashMap<>(java.util.Map.of("reportedUsers", java.util.Map.of("data", reportedUsers)));
    if (report.getGameId() != null) {
      relationships.put("game", java.util.Map.of("data", java.util.Map.of("type", "game", "id", report.getGameId())));
    }
    java.util.Map<String, Object> body = java.util.Map.of("data", List.of(java.util.Map.of(
        "type", "moderationReport",
        "attributes", java.util.Map.of("gameIncidentTimecode", report.getGameIncidentTimeCode(), "reportDescription", report.getReportDescription()),
        "relationships", relationships)));
    post(REPORT_ENDPOINT, body, false);
  }

  @Override
  @SneakyThrows
  public void authorize(int playerId, String username, String password) {
    Api apiProperties = clientProperties.getApi();

    ResourceOwnerPasswordResourceDetails details = new ResourceOwnerPasswordResourceDetails();
    details.setClientId(apiProperties.getClientId());
    details.setClientSecret(apiProperties.getClientSecret());
    details.setClientAuthenticationScheme(AuthenticationScheme.header);
    details.setAccessTokenUri(apiProperties.getBaseUrl() + OAUTH_TOKEN_PATH);
    details.setUsername(username);
    details.setPassword(password);

    restTemplate = new OAuth2RestTemplate(details);
    restOperations = templateBuilder
        // Base URL can be changed in login window
        .rootUri(apiProperties.getBaseUrl())
        .configure(restTemplate);

    authorizedLatch.countDown();
  }

  @Override
  public String getAccessToken() {
    return restTemplate.getAccessToken().getValue();
  }

  @NotNull
  private MultiValueMap<String, Object> createFileMultipart(Path file, ByteCountListener listener) {
    MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
    form.add("file", new CountingFileSystemResource(file, listener));
    return form;
  }

  @Override
  public String unsealDemo(String sealBase64, String dpidHex) {
    java.util.Map<String, String> body = java.util.Map.of("seal", sealBase64, "dpid", dpidHex);
    // The API answers 404/409/429 with an explanatory body when the demo is not (yet)
    // recoverable; RestTemplate turns those into HttpStatusCodeException, which the caller
    // surfaces to the user rather than treating as a fault.
    java.util.Map<?, ?> response = post("/demo-seal", body, java.util.Map.class);
    Object key = response == null ? null : response.get("key");
    if (key == null) {
      throw new IllegalStateException("the server did not return a key");
    }
    return key.toString();
  }

  @SneakyThrows
  private void post(String endpointPath, Object request, boolean bufferRequestBody) {
    authorizedLatch.await();
    requestFactory.setBufferRequestBody(bufferRequestBody);

    try {
      // Don't use Void.class here, otherwise Spring won't even try to deserialize error messages in the body
      restOperations.postForEntity(endpointPath, request, String.class);
    } finally {
      requestFactory.setBufferRequestBody(true);
    }
  }

  @SneakyThrows
  private <T> T post(String endpointPath, Object request, Class<T> type) {
    authorizedLatch.await();
    ResponseEntity<T> entity = restOperations.postForEntity(endpointPath, request, type);
    return entity.getBody();
  }

  @SneakyThrows
  private <T> T patch(String endpointPath, Object request, Class<T> type) {
    authorizedLatch.await();
    return restOperations.patchForObject(endpointPath, request, type);
  }

  private void delete(String endpointPath) {
    restOperations.delete(endpointPath);
  }

  private <T> T getOne(String endpointPath, Class<T> type) {
    return restOperations.getForObject(endpointPath, type, Collections.emptyMap());
  }

  @SneakyThrows
  @NotNull
  private <T> T getOne(String endpointPath, Class<T> type, java.util.Map<String, Serializable> params) {
    URI uri = buildRequestUri(endpointPath, toMultiValueMap(params));
    authorizedLatch.await();
    return restOperations.getForObject(uri, type);
  }

  /**
   * Build an absolute, fully percent-encoded request URI for a GET query.
   *
   * <p>Spring's per-component URI encoders treat RSQL operator characters such as
   * ';' (AND) and ',' (OR) as legal query sub-delimiters and leave them literal.
   * A literal ';' is mishandled by proxies built on Go >= 1.17 (e.g. traefik
   * >= 2.3): the semicolon query is silently dropped/garbled, which is what made
   * the "Global Map Pool" filter (getAllRankedMaps) come back empty. To be proxy
   * proof we strict-encode every query parameter name and value (';' -> %3B,
   * ',' -> %2C, '=' -> %3D, ...) and hand RestTemplate a {@link URI} so it does no
   * further (double) encoding. The server URL-decodes once, so the backend
   * (Elide/RSQL) still sees the original characters. Applies to ALL GET queries,
   * not just maps, so any current or future RSQL filter is safe.
   */
  private URI buildRequestUri(String endpointPath, MultiValueMap<String, String> params) {
    UriComponentsBuilder builder = UriComponentsBuilder
        .fromUriString(clientProperties.getApi().getBaseUrl())
        .path(endpointPath);
    params.forEach((name, values) -> {
      String encodedName = UriUtils.encode(name, StandardCharsets.UTF_8);
      for (String value : values) {
        if (value == null || value.isEmpty()) {
          builder.queryParam(encodedName);   // valueless param (e.g. page[totals])
        } else {
          builder.queryParam(encodedName, UriUtils.encode(value, StandardCharsets.UTF_8));
        }
      }
    });
    return builder.build(true).toUri();   // build(true): names/values are already encoded
  }

  private static MultiValueMap<String, String> toMultiValueMap(java.util.Map<String, ? extends Serializable> params) {
    java.util.Map<String, List<String>> multiValues = params.entrySet().stream()
        .collect(Collectors.toMap(Entry::getKey, entry -> Collections.singletonList(String.valueOf(entry.getValue()))));
    return CollectionUtils.toMultiValueMap(multiValues);
  }

  private <T> List<T> getAll(String endpointPath) {
    return getAll(endpointPath, Collections.emptyMap());
  }

  private <T> List<T> getAll(String endpointPath, java.util.Map<String, Serializable> params) {
    return getMany(endpointPath, clientProperties.getApi().getMaxPageSize(), params);
  }

  @SneakyThrows
  private <T> List<T> getMany(String endpointPath, int count, java.util.Map<String, Serializable> params) {
    List<T> result = new LinkedList<>();
    List<T> current = null;
    int page = 1;
    int maxPageSize = clientProperties.getApi().getMaxPageSize();
    while ((current == null || current.size() >= maxPageSize) && result.size() < count) {
      current = getPage(endpointPath, count, page++, params);
      result.addAll(current);
    }
    return result;
  }

  private <T> List<T> getPage(String endpointPath, int pageSize, int page, java.util.Map<String, Serializable> params) {
    java.util.Map<String, List<String>> multiValues = params.entrySet().stream()
        .collect(Collectors.toMap(Entry::getKey, entry -> Collections.singletonList(String.valueOf(entry.getValue()))));

    return getPage(endpointPath, pageSize, page, CollectionUtils.toMultiValueMap(multiValues));
  }

  private <T> JSONAPIDocument<List<T>> getPageWithMeta(String endpointPath, int pageSize, int page, java.util.Map<String, Serializable> params) {
    java.util.Map<String, List<String>> multiValues = params.entrySet().stream()
        .collect(Collectors.toMap(Entry::getKey, entry -> Collections.singletonList(String.valueOf(entry.getValue()))));

    return getPageWithMeta(endpointPath, pageSize, page, CollectionUtils.toMultiValueMap(multiValues));
  }

  @SneakyThrows
  private <T> List<T> getAllNoPaging(String endpointPath, java.util.Map<String, String> params) {
    URI uri = buildRequestUri(endpointPath, toMultiValueMap(params));
    authorizedLatch.await();
    return restOperations.getForObject(uri, List.class);
  }

  @SneakyThrows
  private <T> List<T> getPage(String endpointPath, int pageSize, int page, MultiValueMap<String, String> params) {
    MultiValueMap<String, String> p = new LinkedMultiValueMap<>(params);
    p.set("page[size]", String.valueOf(pageSize));
    p.set("page[number]", String.valueOf(page));
    URI uri = buildRequestUri(endpointPath, p);
    authorizedLatch.await();
    return restOperations.getForObject(uri, List.class);
  }

  @SneakyThrows
  private <T> JSONAPIDocument<List<T>> getPageWithMeta(String endpointPath, int pageSize, int page, MultiValueMap<String, String> params) {
    MultiValueMap<String, String> p = new LinkedMultiValueMap<>(params);
    p.set("page[size]", String.valueOf(pageSize));
    p.set("page[number]", String.valueOf(page));
    p.add("page[totals]", "");   // valueless query param -> rendered as "page[totals]"
    URI uri = buildRequestUri(endpointPath, p);
    authorizedLatch.await();
    return restOperations.getForObject(uri, JSONAPIDocument.class);
  }
}
