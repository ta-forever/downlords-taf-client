package com.faforever.client.remote;

import com.faforever.client.api.FafApiAccessor;
import com.faforever.client.api.dto.AchievementDefinition;
import com.faforever.client.api.dto.CoopResult;
import com.faforever.client.api.dto.FeaturedModFile;
import com.faforever.client.api.dto.Game;
import com.faforever.client.api.dto.GameReview;
import com.faforever.client.api.dto.Map;
import com.faforever.client.api.dto.MapPoolAssignment;
import com.faforever.client.api.dto.MapVersion;
import com.faforever.client.api.dto.MapVersionReview;
import com.faforever.client.api.dto.MatchmakerQueueMapPool;
import com.faforever.client.api.dto.Mod;
import com.faforever.client.api.dto.ModVersionReview;
import com.faforever.client.api.dto.PlayerAchievement;
import com.faforever.client.chat.avatar.AvatarBean;
import com.faforever.client.chat.avatar.event.AvatarChangedEvent;
import com.faforever.client.clan.Clan;
import com.faforever.client.config.CacheNames;
import com.faforever.client.coop.CoopMission;
import com.faforever.client.domain.RatingHistoryDataPoint;
import com.faforever.client.fa.relay.GpgGameMessage;
import com.faforever.client.game.NewGameInfo;
import com.faforever.client.i18n.I18n;
import com.faforever.client.leaderboard.Leaderboard;
import com.faforever.client.leaderboard.LeaderboardEntry;
import com.faforever.client.map.MapBean;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.FeaturedModVersion;
import com.faforever.client.mod.ModVersion;
import com.faforever.client.net.ConnectionState;
import com.faforever.client.player.Player;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.remote.domain.GameEndedMessage;
import com.faforever.client.remote.domain.GameLaunchMessage;
import com.faforever.client.remote.domain.WatchTicketMessage;
import com.faforever.client.remote.domain.IceMessage;
import com.faforever.client.remote.domain.IceServersServerMessage.IceServer;
import com.faforever.client.remote.domain.LoginMessage;
import com.faforever.client.remote.domain.PeriodType;
import com.faforever.client.remote.domain.ServerMessage;
import com.faforever.client.replay.Replay;
import com.faforever.client.reporting.ModerationReport;
import com.faforever.client.task.ResourceLocks;
import com.faforever.client.teammatchmaking.MatchmakingQueue;
import com.faforever.client.tournament.TournamentBean;
import com.faforever.client.tutorial.TutorialCategory;
import com.faforever.client.util.LogTailUtil;
import com.faforever.client.util.Tuple;
import com.faforever.client.util.ZipUtil;
import com.faforever.client.vault.review.Review;
import com.faforever.client.vault.search.SearchController.SearchConfig;
import com.faforever.client.vault.search.SearchController.SortConfig;
import com.faforever.commons.io.ByteCountListener;
import com.google.common.eventbus.EventBus;
import javafx.beans.property.ReadOnlyObjectProperty;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static java.util.stream.Collectors.toList;

@Lazy
@Service
@RequiredArgsConstructor
@Slf4j
public class FafService {

  /**
   * Least time between two refreshes of the featured mod list for unknown replay hashes. Vault cards
   * look hashes up too, and replays of unreleased or mixed builds never match any version.
   */
  private static final Duration FEATURED_MODS_REFRESH_INTERVAL = Duration.ofMinutes(5);

  private final PreferencesService preferencesService;
  private final FafServerAccessor fafServerAccessor;
  private final FafApiAccessor fafApiAccessor;
  private final EventBus eventBus;
  private final I18n i18n;

  private Instant lastFeaturedModsRefresh = Instant.EPOCH;

  public <T extends ServerMessage> void addOnMessageListener(Class<T> type, Consumer<T> listener) {
    fafServerAccessor.addOnMessageListener(type, listener);
  }

  public <T extends ServerMessage> void removeOnMessageListener(Class<T> type, Consumer<T> listener) {
    fafServerAccessor.removeOnMessageListener(type, listener);
  }

  public CompletableFuture<GameLaunchMessage> requestHostGame(NewGameInfo newGameInfo) {
    return fafServerAccessor.requestHostGame(newGameInfo);
  }

  public ReadOnlyObjectProperty<ConnectionState> connectionStateProperty() {
    return fafServerAccessor.connectionStateProperty();
  }

  public CompletableFuture<GameLaunchMessage> requestJoinGame(int gameId, String password, String modTechnical) {
    return fafServerAccessor.requestJoinGame(gameId, password, modTechnical);
  }

  public CompletableFuture<WatchTicketMessage> requestWatchTicket(int gameId) {
    return fafServerAccessor.requestWatchTicket(gameId);
  }

  public CompletableFuture<GameLaunchMessage> startSearchMatchmaker() {
    return fafServerAccessor.startSearchMatchmaker();
  }

  public void stopSearchMatchmaker() {
    fafServerAccessor.stopSearchMatchmaker();
  }

  public void requestMatchmakerInfo() {
    fafServerAccessor.requestMatchmakerInfo();
  }

  public void sendGpgGameMessage(GpgGameMessage message) {
    fafServerAccessor.sendGpgMessage(message);
  }

  public CompletableFuture<LoginMessage> connectAndLogIn(String username, String password) {
    return fafServerAccessor.connectAndLogIn(username, password);
  }

  public void disconnect() {
    fafServerAccessor.disconnect();
  }

  public void addFriend(Player player) {
    fafServerAccessor.addFriend(player.getId());
  }

  public void addFoe(Player player) {
    fafServerAccessor.addFoe(player.getId());
  }

  public void removeFriend(Player player) {
    fafServerAccessor.removeFriend(player.getId());
  }

  public void removeFoe(Player player) {
    fafServerAccessor.removeFoe(player.getId());
  }

  @Async
  public void notifyGameEnded() {
    fafServerAccessor.sendGpgMessage(new GameEndedMessage());
  }

  public void resetIdleSince() { fafServerAccessor.resetIdleSince(); }

  @Async
  public CompletableFuture<List<Leaderboard>> getLeaderboards() {
    return CompletableFuture.completedFuture(fafApiAccessor.getLeaderboards().stream()
        .map(Leaderboard::fromDto)
        .collect(toList()));
  }

  @Async
  public CompletableFuture<List<LeaderboardEntry>> getLeaderboardEntriesForPlayer(int playerId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getLeaderboardEntriesForPlayer(playerId)
        .stream()
        .map(LeaderboardEntry::fromDto)
        .collect(toList()));
  }

  @Async
  public CompletableFuture<List<LeaderboardEntry>> getAllLeaderboardEntries(String leaderboardTechnicalName) {
    return CompletableFuture.completedFuture(fafApiAccessor.getAllLeaderboardEntries(leaderboardTechnicalName)
        .parallelStream()
        .map(LeaderboardEntry::fromDto)
        .collect(toList()));
  }

  @Async
  public CompletableFuture<Tuple<List<LeaderboardEntry>, Integer>> getLeaderboardEntriesWithPageCount(String leaderboardTechnicalName, int count, int page) {
    Tuple<List<com.faforever.client.api.dto.LeaderboardEntry>, java.util.Map<String, ?>> tuple = fafApiAccessor.getLeaderboardEntriesWithMeta(leaderboardTechnicalName, count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(LeaderboardEntry::fromDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<List<ModVersion>> getMods() {
    return CompletableFuture.completedFuture(fafApiAccessor.getMods().stream()
        .map(ModVersion::fromModDto)
        .collect(toList()));
  }

  @Async
  public CompletableFuture<com.faforever.client.mod.ModVersion> getModVersion(String uid) {
    return CompletableFuture.completedFuture(com.faforever.client.mod.ModVersion.fromDto(fafApiAccessor.getModVersion(uid), null));
  }

  public void reconnect() {
    fafServerAccessor.reconnect();
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> getMostPlayedMapsWithPageCount(int count, int page) {
    Tuple<List<Map>, java.util.Map<String, ?>> tuple = fafApiAccessor.getMostPlayedMapsWithMeta(count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(MapBean::fromMapDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> getMapsByIdWithPageCount(List<Integer> mapIdList, int count, int page) {
    Tuple<List<Map>, java.util.Map<String, ?>> tuple = fafApiAccessor.getMapsByIdWithMeta(mapIdList, count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(MapBean::fromMapDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> getHighestRatedMapsWithPageCount(int count, int page) {
    Tuple<List<Map>, java.util.Map<String, ?>> tuple = fafApiAccessor.getHighestRatedMapsWithMeta(count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(MapBean::fromMapDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> getNewestMapsWithPageCount(int count, int page) {
    Tuple<List<Map>, java.util.Map<String, ?>> tuple = fafApiAccessor.getNewestMapsWithMeta(count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(MapBean::fromMapDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<List<CoopMission>> getCoopMaps() {
    return CompletableFuture.completedFuture(fafApiAccessor.getCoopMissions().stream()
        .map(CoopMission::fromCoopInfo)
        .collect(toList()));
  }

  @Async
  public CompletableFuture<List<AvatarBean>> getAvailableAvatars() {
    return CompletableFuture.completedFuture(fafServerAccessor.getAvailableAvatars().stream()
        .map(AvatarBean::fromAvatar)
        .collect(Collectors.toList()));
  }

  @Async
  public CompletableFuture<Set<String>> getPermissions() {
    return CompletableFuture.completedFuture(fafApiAccessor.getOwnPlayer().getPermissions());
  }

  public void selectAvatar(AvatarBean avatar) {
    fafServerAccessor.selectAvatar(avatar == null ? null : avatar.getUrl());
    eventBus.post(new AvatarChangedEvent(avatar));
  }

  @CacheEvict(CacheNames.MODS)
  public void evictModsCache() {
    // Cache eviction by annotation
  }

  @Async
  public CompletableFuture<List<CoopResult>> getCoopLeaderboard(CoopMission mission, int numberOfPlayers) {
    return CompletableFuture.completedFuture(fafApiAccessor.getCoopLeaderboard(mission.getId(), numberOfPlayers));
  }

  @Async
  public CompletableFuture<List<RatingHistoryDataPoint>> getRatingHistory(int playerId, int leaderboardId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getRatingJournal(playerId, leaderboardId)
        .parallelStream()
        .filter(gamePlayerStats -> gamePlayerStats.getCreateTime() != null
            && gamePlayerStats.getMeanAfter() != null
            && gamePlayerStats.getDeviationAfter() != null)
        .map(entry -> new RatingHistoryDataPoint(entry.getGamePlayerStats().getScore(), entry.getGamePlayerStats().getScoreTime(), entry.getMeanAfter(), entry.getDeviationAfter()))
        .collect(Collectors.toList()));
  }

  @Async
  public CompletableFuture<List<FeaturedMod>> getFeaturedMods() {
    List<com.faforever.client.api.dto.FeaturedMod> dtos = fafApiAccessor.getFeaturedMods();
    List<com.faforever.client.mod.FeaturedMod> mods = dtos.stream()
        .sorted(Comparator.comparingInt(com.faforever.client.api.dto.FeaturedMod::getOrder))
        .map(dto -> FeaturedMod.fromDto(dto, i18n))
        .collect(Collectors.toList());
    return CompletableFuture.completedFuture(mods);
  }

  /**
   * Finds the featured mod whose version has the given units hash. The featured mod list is cached for a
   * day, so a hash it doesn't know may belong to a version released since: refresh the list and look again.
   */
  @Async
  public CompletableFuture<FeaturedMod> findFeaturedModByTaDemoModHash(String taDemoModHash) {
    return findCachedFeaturedModByTaDemoModHash(taDemoModHash)
        .thenCompose(featuredMod -> {
          if (featuredMod != null || taDemoModHash == null || taDemoModHash.isBlank()) {
            return CompletableFuture.completedFuture(featuredMod);
          }
          refreshFeaturedModsIfDue();
          return findCachedFeaturedModByTaDemoModHash(taDemoModHash);
        });
  }

  /** Synchronized so that concurrent lookups wait for the one refresh and then see its result. */
  private synchronized void refreshFeaturedModsIfDue() {
    Instant now = Instant.now();
    if (now.isBefore(lastFeaturedModsRefresh.plus(FEATURED_MODS_REFRESH_INTERVAL))) {
      return;
    }
    lastFeaturedModsRefresh = now;
    try {
      fafApiAccessor.refreshFeaturedMods();
    } catch (Exception e) {
      log.warn("Could not refresh the featured mods", e);
    }
  }

  private CompletableFuture<FeaturedMod> findCachedFeaturedModByTaDemoModHash(String taDemoModHash) {
    return getFeaturedMods().thenApply(featuredMods -> {
      for (FeaturedMod featuredMod : featuredMods) {
        for (FeaturedModVersion featuredModVersion : featuredMod.getVersions()) {
          if (featuredModVersion.getTaHash().equals(taDemoModHash)) {
            featuredMod.getVersions().clear();
            featuredMod.getVersions().add(featuredModVersion);
            return featuredMod;
          }
        }
      }
      return null;
    });
  }

  @Async
  public CompletableFuture<List<FeaturedModFile>> getFeaturedModFiles(FeaturedMod featuredMod, Integer version) {
    return CompletableFuture.completedFuture(fafApiAccessor.getFeaturedModFiles(featuredMod, version));
  }

  @Async
  public CompletableFuture<Tuple<List<Replay>, Integer>> getNewestReplaysWithPageCount(int topElementCount, int page) {
    Tuple<List<Game>, java.util.Map<String, ?>> tuple = fafApiAccessor.getNewestReplaysWithMeta(topElementCount, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(dto -> Replay.fromDto(dto, i18n))
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Tuple<List<Replay>, Integer>> getHighestRatedReplaysWithPageCount(int topElementCount, int page) {
    Tuple<List<Game>, java.util.Map<String, ?>> tuple = fafApiAccessor.getHighestRatedReplaysWithMeta(topElementCount, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(dto -> Replay.fromDto(dto, i18n))
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  public void uploadMod(Path modFile, ByteCountListener byteListener) {
    fafApiAccessor.uploadMod(modFile, byteListener);
  }

  public void uploadGameLogs(int gameId, String context, String modTechnical) {
    log.info("[uploadGameLogs] submitting logs to TAF for game ID={}, mod={}", gameId, modTechnical);
    File logClient = preferencesService.getFafLogDirectory().resolve("client.log").toFile();
    File logIceAdapter = preferencesService.getIceAdapterLogDirectory().resolve("ice-adapter.log").toFile();
    File logLauncher = preferencesService.getMostRecentLogFile("talauncher").orElse(Path.of("")).toFile();
    File logGpgnet4ta = preferencesService.getMostRecentLogFile("game").orElse(Path.of("")).toFile();
    File logReplay = preferencesService.getMostRecentLogFile("replay").orElse(Path.of("")).toFile();
    Path targetZipFile = preferencesService.getFafLogDirectory().resolve(String.format("game_logs_%d.zip", gameId));

    File taErrorLog = null;
    File tdrawLog = null;
    if (modTechnical != null) {
      Path installedPath = preferencesService.getTotalAnnihilation(modTechnical).getInstalledPath();
      if (installedPath != null) { // Library games have no install folder of their own
        taErrorLog = installedPath.resolve("ErrorLog.txt").toFile();
        tdrawLog = installedPath.resolve("tdrawlog.txt").toFile();
      }
    }

    java.util.List<File> fileList = new java.util.ArrayList<>(java.util.Arrays.asList(
        logClient, logIceAdapter, logLauncher,
        logGpgnet4ta, logReplay, taErrorLog, tdrawLog));
    // A hard JVM crash often fails to flush logback's final lines, so the hs_err_pid*.log the JVM
    // writes is the only record of what killed the client. Bundle any recent ones too.
    fileList.addAll(collectRecentJvmCrashLogs());
    // tplayx writes its own log next to TotalA.exe; it is the only place a recorder exception is
    // reported, and those can take TotalA.exe down with them (game 187889).
    fileList.addAll(collectRecentRecorderLogs(modTechnical));
    // Open Annihilation games have no TotalA.exe logs; what OA printed, the launch file the client gave it and
    // the status lines it reported are the equivalent (written by OaLaunchServer, named after the game id).
    for (String name : new String[]{"oa_%d.log", "oa_%d.oalaunch", "oa_status_%d.jsonl"}) {
      File oaFile = preferencesService.getFafLogDirectory().resolve(String.format(name, gameId)).toFile();
      if (oaFile.isFile()) {
        fileList.add(oaFile);
      }
    }

    File[] files = fileList.stream()
        .filter(Objects::nonNull)
        .toArray(File[]::new);

    // Verbose logs (client.log, ice-adapter.log, ...) can each be many MB, but the API caps the whole
    // zip at ~1 MB. Rather than dropping a whole file (which would lose the crash tail we care about),
    // replace any oversized text log with just its last PER_LOG_TAIL_BYTES — the most recent activity,
    // i.e. closest to the crash. Tailed copies keep the original file name (placed in a temp dir).
    Path tailTempDir = null;
    try {
      tailTempDir = Files.createTempDirectory("taf-log-upload-");
      files = LogTailUtil.tailLargeTextLogs(files, tailTempDir, PER_LOG_TAIL_BYTES);

      java.util.Arrays.sort(files, Comparator.comparingLong(File::length).reversed());

      int MAX_FILE_SIZE = 1000000; // limited by MAX_FILE_SIZE on the API side
      while (true) {
        ZipUtil.zipFile(files, targetZipFile.toFile(), true);
        long zipFileSize = targetZipFile.toFile().length();
        if (zipFileSize <= MAX_FILE_SIZE) {
          break;
        }

        // Fallback (rare, even after tailing): drop the largest remaining file and re-zip.
        if (files.length > 0) {
          log.info("[uploadGameLogs] zipfile too large ({} bytes). Excluding {} ({} bytes) from upload",
              zipFileSize, files[0].toString(), files[0].length());
          files = java.util.Arrays.copyOfRange(files, 1, files.length);
        } else {
          break;
        }
      }

      if (files.length > 0) {
        ResourceLocks.acquireUploadLock();
        fafApiAccessor.uploadGameLogs(targetZipFile, context, gameId, (written, total) -> {
        });
        if (modTechnical != null) {
          this.removeErrorLog(modTechnical);
          this.removeReplay0Log();
        }
      }

    } catch (Exception e) {
      log.error("[uploadGameLogs] unable to submit logs", e);
    } finally {
      try { ResourceLocks.freeUploadLock(); } catch(Exception ignored) {}
      try { Files.delete(targetZipFile); } catch(Exception ignored) {}
      LogTailUtil.deleteRecursivelyQuietly(tailTempDir);
    }
  }

  /** Per-text-log byte cap applied before zipping; we keep the last this-many bytes of oversized logs. */
  private static final long PER_LOG_TAIL_BYTES = 400_000;
  private static final int MAX_RECORDER_LOGS = 3;

  /**
   * Best-effort collection of JVM fatal-error logs (hs_err_pid*.log) modified in the last few days.
   * The JVM writes these to its working directory, or the temp dir when the working dir is not
   * writable (e.g. an installed client under Program Files), so we scan both plus the faf log dir.
   * De-duplicated by file name.
   */
  private java.util.List<File> collectRecentJvmCrashLogs() {
    long cutoff = System.currentTimeMillis() - java.time.Duration.ofDays(3).toMillis();
    java.util.LinkedHashMap<String, File> byName = new java.util.LinkedHashMap<>();
    java.util.List<Path> dirs = new java.util.ArrayList<>();
    try {
      dirs.add(preferencesService.getFafLogDirectory());
    } catch (Exception ignored) {
      // log dir not resolvable; skip it
    }
    for (String prop : new String[]{"user.dir", "java.io.tmpdir"}) {
      String value = System.getProperty(prop);
      if (value != null) {
        dirs.add(Path.of(value));
      }
    }
    for (Path dir : dirs) {
      if (dir == null || !Files.isDirectory(dir)) {
        continue;
      }
      try (java.util.stream.Stream<Path> stream = Files.list(dir)) {
        stream
            .filter(p -> {
              String name = p.getFileName().toString();
              return name.startsWith("hs_err_pid") && name.endsWith(".log");
            })
            .map(Path::toFile)
            .filter(f -> f.lastModified() >= cutoff)
            .forEach(f -> byName.putIfAbsent(f.getName(), f));
      } catch (IOException e) {
        log.debug("[collectRecentJvmCrashLogs] could not scan {}: {}", dir, e.toString());
      }
    }
    if (!byName.isEmpty()) {
      log.info("[collectRecentJvmCrashLogs] including {} JVM crash log(s) in upload", byName.size());
    }
    return new java.util.ArrayList<>(byName.values());
  }

  /**
   * The most recent {@value #MAX_RECORDER_LOGS} {@code TA Demo Recorder Log -*.txt} files from the TA
   * install directory. tplayx writes one per run, and the run that matters is not always the last —
   * the client can start a new TA before the upload happens.
   */
  private java.util.List<File> collectRecentRecorderLogs(String modTechnical) {
    if (modTechnical == null) {
      return java.util.List.of();
    }
    Path taPath = preferencesService.getTotalAnnihilation(modTechnical).getInstalledPath();
    if (taPath == null || !Files.isDirectory(taPath)) {
      return java.util.List.of();
    }
    try (java.util.stream.Stream<Path> stream = Files.list(taPath)) {
      java.util.List<File> recent = stream
          .filter(p -> {
            String name = p.getFileName().toString();
            return name.startsWith("TA Demo Recorder Log -") && name.endsWith(".txt");
          })
          .map(Path::toFile)
          // by mtime: the timestamp in the name is dd.mm.yyyy and does not sort as a string
          .sorted(Comparator.comparingLong(File::lastModified).reversed())
          .limit(MAX_RECORDER_LOGS)
          .collect(java.util.stream.Collectors.toList());
      if (!recent.isEmpty()) {
        log.info("[collectRecentRecorderLogs] including {} recorder log(s) in upload", recent.size());
      }
      return recent;
    } catch (IOException e) {
      log.debug("[collectRecentRecorderLogs] could not scan {}: {}", taPath, e.toString());
      return java.util.List.of();
    }
  }

  private void removeErrorLog(String modTechnical) {
    Path taPath = preferencesService.getTotalAnnihilation(modTechnical).getInstalledPath();
    if (taPath == null) {
      return;
    }
    Path errorLogPath = taPath.resolve("ErrorLog.txt");

    if (Files.exists(errorLogPath)) {
      int i=1;
      Path backupPath;
      do {
        backupPath = taPath.resolve(String.format("ErrorLog(%d).txt", i++));
      }
      while (Files.exists(backupPath));
      try {
        Files.move(errorLogPath, backupPath);
      } catch (IOException e) {
        log.warn("Unable to move ErrorLog.txt: {}", e.getMessage());
      }
    }
  }

  private void removeReplay0Log() {
    Path path = preferencesService.getFafLogDirectory().resolve("replay_0.log");
    try {
      Files.deleteIfExists(path);
    } catch (IOException e) {
      log.warn("Unable to move replay_0.log: {}", e.getMessage());
    }
  }

  public void uploadGameLogs(Path gameLogsFile, String context, int id, ByteCountListener byteListener) {
    fafApiAccessor.uploadGameLogs(gameLogsFile, context, id, byteListener);
  }

  @Async
  public CompletableFuture<List<PlayerAchievement>> getPlayerAchievements(int playerId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getPlayerAchievements(playerId));
  }

  @Async
  public CompletableFuture<List<AchievementDefinition>> getAchievementDefinitions() {
    return CompletableFuture.completedFuture(fafApiAccessor.getAchievementDefinitions());
  }

  @Async
  public CompletableFuture<AchievementDefinition> getAchievementDefinition(String achievementId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getAchievementDefinition(achievementId));
  }

  @Async
  public CompletableFuture<Tuple<List<Replay>, Integer>> findReplaysByQueryWithPageCount(String query, int maxResults, int page, SortConfig sortConfig) {
    Tuple<List<Game>, java.util.Map<String, ?>> tuple = fafApiAccessor.findReplaysByQueryWithMeta(query, maxResults, page, sortConfig);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(dto -> Replay.fromDto(dto, i18n))
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> findMapsByQueryWithPageCount(SearchConfig query, int count, int page) {
    Tuple<List<Map>, java.util.Map<String, ?>> tuple = fafApiAccessor.findMapsByQueryWithMeta(query, count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(MapBean::fromMapDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Optional<MapBean>> findMapByName(String displayName) {
    return CompletableFuture.completedFuture(
        fafApiAccessor.findMapsByName(displayName, 1, false).stream()
            .map(MapBean::fromMapVersionDto)
            .findAny()
    );
  }

  @Async
  public CompletableFuture<List<MapBean>> findMapsByName(String displayName) {
    return CompletableFuture.completedFuture(
        fafApiAccessor.findMapsByName(displayName, 1000, true).stream()
            .map(MapBean::fromMapVersionDto)
            .collect(toList()));
  }

  @Async
  public CompletableFuture<Optional<MapBean>> findMapVersion(String displayName, String crc) {
    return CompletableFuture.completedFuture(
        fafApiAccessor.findMapsByName(displayName, 1000, true).stream()
            .filter(map -> map.getCrc().equals(crc))
            .map(MapBean::fromMapVersionDto)
            .findAny()
    );
  }

  @Async
  public CompletableFuture<Optional<MapBean>> findMapByTaDemoMapHash(String taDemoMapHash) {
    return CompletableFuture.completedFuture(fafApiAccessor.findMapByTaDemoMapHash(taDemoMapHash)
        .map(MapBean::fromMapVersionDto));
  }

  @Async
  public CompletableFuture<Optional<MapBean>> getMapLatestVersion(String displayName) {
    return CompletableFuture.completedFuture(
        fafApiAccessor.findMapsByName(displayName, 1, true).stream()
            .map(mapVersion -> mapVersion.getMap().getLatestVersion())
            .map(MapBean::fromMapVersionDto)
            .findAny()
    );
  }

  public CompletableFuture<List<Player>> getPlayersByIds(Collection<Integer> playerIds) {
    return CompletableFuture.completedFuture(fafApiAccessor.getPlayersByIds(playerIds).stream()
        .map(Player::fromDto)
        .collect(toList()));
  }

  public CompletableFuture<Optional<Player>> queryPlayerByName(String playerName) {
    return CompletableFuture.completedFuture(fafApiAccessor.queryPlayerByName(playerName).map(Player::fromDto));
  }

  /** Wildcard player search by login prefix. Returns up to {@code limit} matches
   *  including offline players. Used by the team-tournament invite UI. */
  @Async
  public CompletableFuture<java.util.List<com.faforever.client.api.dto.TournamentTeam>>
      getTournamentTeams(int tournamentId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getTournamentTeams(tournamentId));
  }

  @Async
  public CompletableFuture<java.util.List<com.faforever.client.api.dto.TournamentTeamInvite>>
      getPendingInvitesForPlayer(int playerId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getPendingInvitesForPlayer(playerId));
  }

  @Async
  public CompletableFuture<java.util.List<com.faforever.client.api.dto.Player>>
      findPlayersByLoginPrefix(String prefix, int limit) {
    return CompletableFuture.completedFuture(
        fafApiAccessor.findPlayersByLoginPrefix(prefix, limit));
  }

  /** One page of players (offline ones included) sorted by login; second is the total page count. */
  @Async
  public CompletableFuture<Tuple<List<Player>, Integer>> findPlayersByLoginPrefixWithPageCount(String prefix, int count, int page) {
    Tuple<List<com.faforever.client.api.dto.Player>, java.util.Map<String, ?>> tuple = fafApiAccessor.findPlayersByLoginPrefixWithMeta(prefix, count, page);
    Object pageMeta = tuple.getSecond() == null ? null : tuple.getSecond().get("page");
    int totalPages = pageMeta instanceof java.util.Map<?, ?> map && map.get("totalPages") instanceof Number number ? number.intValue() : 0;
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst().stream()
        .map(Player::fromDto)
        .collect(toList()), totalPages));
  }

  @Async
  public CompletableFuture<Void> saveGameReview(Review review, int gameId) {
    GameReview gameReview = (GameReview) new GameReview()
        .setScore(review.getScore().byteValue())
        .setText(review.getText());

    if (review.getId() == null) {
      Assert.notNull(review.getPlayer(), "Player ID must be set");
      GameReview updatedReview = fafApiAccessor.createGameReview(
          (GameReview) gameReview
              .setGame(new Game().setId(String.valueOf(gameId)))
              .setPlayer(new com.faforever.client.api.dto.Player().setId(String.valueOf(review.getPlayer().getId())))
      );
      review.setId(updatedReview.getId());
    } else {
      fafApiAccessor.updateGameReview((GameReview) gameReview.setId(review.getId()));
    }
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Void> saveModVersionReview(Review review, String modVersionId) {
    ModVersionReview modVersionReview = (ModVersionReview) new ModVersionReview()
        .setScore(review.getScore().byteValue())
        .setText(review.getText());

    if (review.getId() == null) {
      Assert.notNull(review.getPlayer(), "Player ID must be set");
      ModVersionReview updatedReview = fafApiAccessor.createModVersionReview(
          (ModVersionReview) modVersionReview
              .setModVersion(new com.faforever.client.api.dto.ModVersion().setId(String.valueOf(modVersionId)))
              .setId(String.valueOf(review.getId()))
              .setPlayer(new com.faforever.client.api.dto.Player().setId(String.valueOf(review.getPlayer().getId())))
      );
      review.setId(updatedReview.getId());
    } else {
      fafApiAccessor.updateModVersionReview((ModVersionReview) modVersionReview.setId(review.getId()));
    }
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Void> saveMapVersionReview(Review review, String mapVersionId) {
    MapVersionReview mapVersionReview = (MapVersionReview) new MapVersionReview()
        .setScore(review.getScore().byteValue())
        .setText(review.getText());

    if (review.getId() == null) {
      Assert.notNull(review.getPlayer(), "Player ID must be set");
      MapVersionReview updatedReview = fafApiAccessor.createMapVersionReview(
          (MapVersionReview) mapVersionReview
              .setMapVersion(new MapVersion().setId(mapVersionId))
              .setId(String.valueOf(review.getId()))
              .setPlayer(new com.faforever.client.api.dto.Player().setId(String.valueOf(review.getPlayer().getId())))
      );
      review.setId(updatedReview.getId());
    } else {
      fafApiAccessor.updateMapVersionReview((MapVersionReview) mapVersionReview.setId(review.getId()));
    }

    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Optional<Replay>> getLastGameOnMap(int playerId, String mapVersionId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getLastGamesOnMap(playerId, mapVersionId, 1).stream()
        .map(dto -> Replay.fromDto(dto, i18n))
        .findFirst());
  }

  @Async
  public CompletableFuture<Void> deleteGameReview(Review review) {
    fafApiAccessor.deleteGameReview(review.getId());
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Void> deleteMapVersionReview(Review review) {
    fafApiAccessor.deleteMapVersionReview(review.getId());
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Void> deleteModVersionReview(Review review) {
    fafApiAccessor.deleteModVersionReview(review.getId());
    return CompletableFuture.completedFuture(null);
  }

  public CompletableFuture<Optional<Replay>> findReplayById(int id) {
    return CompletableFuture.completedFuture(fafApiAccessor.findReplayById(id)
        .map(dto -> Replay.fromDto(dto, i18n)));
  }

  public CompletableFuture<List<IceServer>> getIceServers() {
    return fafServerAccessor.getIceServers();
  }

  public void restoreGameSession(int id) {
    fafServerAccessor.restoreGameSession(id);
  }

  @Async
  public CompletableFuture<Tuple<List<ModVersion>, Integer>> findModsByQueryWithPageCount(SearchConfig query, int count, int page) {
    Tuple<List<Mod>, java.util.Map<String, ?>> tuple = fafApiAccessor.findModsByQueryWithMeta(query, count, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(ModVersion::fromModDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> getMatchmakerMapsWithPageCount(int matchmakerQueueId, float rating, int count, int page) {
    List<MapPoolAssignment> poolAssignments = fafApiAccessor.getMatchmakerPoolMaps(matchmakerQueueId, rating);
    List<MapBean> mapVersions = poolAssignments.stream()
        .map(MapPoolAssignment::getMapVersion)
        .distinct()
        .filter(Objects::nonNull)
        .map(MapBean::fromMapVersionDto)
        .collect(Collectors.toList());
    mapVersions.sort(Comparator.comparing(MapBean::getSize).thenComparing(MapBean::getMapName, String.CASE_INSENSITIVE_ORDER));
    return paginateResult(count, page, mapVersions);
  }

  @Async
  public CompletableFuture<List<MatchmakingQueue>> getMatchmakerQueueMapPools() {
    List<MatchmakerQueueMapPool> queues = fafApiAccessor.getMatchmakerQueueMapPools();
    List<MatchmakingQueue> result = queues.stream()
        .map(dto -> MatchmakingQueue.fromMatchmakerQueueMapPoolDto(dto, i18n))
        .toList();
    return CompletableFuture.completedFuture(result);
  }

  @Async
  public CompletableFuture<List<MapBean>> getAllRankedMaps() {
    List<MapBean> mapVersions = fafApiAccessor.getAllRankedMaps().stream()
        .distinct()
        .filter(Objects::nonNull)
        .map(MapBean::fromMapDto)
        .collect(Collectors.toList());

    return CompletableFuture.completedFuture(mapVersions);
  }

  @NotNull
  private <T> CompletableFuture<Tuple<List<T>, Integer>> paginateResult(int count, int page, List<T> results) {
    int totalPages = (results.size() - 1) / count + 1;
    return CompletableFuture.completedFuture(new Tuple<>(results
        .stream()
        .skip((long) (page - 1) * count)
        .limit(count)
        .collect(toList()),
        totalPages));
  }

  @Async
  public CompletableFuture<Optional<MatchmakingQueue>> getMatchmakerQueue(String technicalName) {
    return CompletableFuture.completedFuture(fafApiAccessor.getMatchmakerQueue(technicalName)
        .map(dto -> MatchmakingQueue.fromDto(dto, i18n)));
  }

  @Async
  public CompletableFuture<List<MatchmakingQueue>> getMatchmakerQueuesByMod(String modTechnicalName) {
    return CompletableFuture.completedFuture(fafApiAccessor.getMatchmakerQueuesByMod(modTechnicalName)
        .stream()
        .map(dto -> MatchmakingQueue.fromDto(dto, i18n))
        .collect(Collectors.toList()));
  }

  @Async
  public CompletableFuture<Optional<Clan>> getClanByTag(String tag) {
    return CompletableFuture.completedFuture(fafApiAccessor.getClanByTag(tag)
        .map(Clan::fromDto));
  }

  public Optional<MapBean> findMapById(String id) {
    return fafApiAccessor.findMapVersionById(id)
        .map(MapBean::fromMapVersionDto);
  }

  public void sendIceMessage(int remotePlayerId, Object message) {
    fafServerAccessor.sendGpgMessage(new IceMessage(remotePlayerId, message));
  }

  @Async
  public CompletableFuture<List<TournamentBean>> getAllTournaments() {
    return CompletableFuture.completedFuture(fafApiAccessor.getAllTournaments()
        .stream()
        .map(TournamentBean::fromTournamentDto)
        .collect(toList()));
  }

  @Async
  public CompletableFuture<TournamentBean> getTournamentById(String id) {
    com.faforever.client.api.dto.Tournament dto = fafApiAccessor.getTournamentById(id);
    return CompletableFuture.completedFuture(dto != null ? TournamentBean.fromTournamentDto(dto) : null);
  }

  @Async
  public CompletableFuture<List<com.faforever.client.api.dto.PlayerTournamentSummary>> getHallOfFame(Integer featuredModId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getHallOfFame(featuredModId));
  }

  public CompletableFuture<List<com.faforever.client.api.dto.PlayerTournamentSummary>> getPlayerTournamentSummary(int playerId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getPlayerTournamentSummary(playerId));
  }

  @Async
  public CompletableFuture<List<Integer>> getPlayerTournamentGameIds(int playerId, Integer featuredModId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getPlayerTournamentGameIds(playerId, featuredModId));
  }

  @Async
  public CompletableFuture<List<ModerationReport>> getAllModerationReports(int playerId) {
    return CompletableFuture.completedFuture(fafApiAccessor.getPlayerModerationReports(playerId)
        .stream()
        .map(ModerationReport::fromReportDto)
        .collect(toList()));
  }

  public CompletableFuture<Void> postModerationReport(ModerationReport report) {
    fafApiAccessor.postModerationReport(report);
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Tuple<List<MapBean>, Integer>> getOwnedMapsWithPageCount(int playerId, int loadMoreCount, int page) {
    Tuple<List<MapVersion>, java.util.Map<String, ?>> tuple = fafApiAccessor.getOwnedMapsWithMeta(playerId, loadMoreCount, page);
    return CompletableFuture.completedFuture(new Tuple<>(tuple.getFirst()
        .parallelStream()
        .map(MapBean::fromMapVersionDto)
        .collect(toList()),
        ((HashMap<String, Integer>) tuple.getSecond().get("page")).get("totalPages")));
  }

  @Async
  public CompletableFuture<Void> hideMapVersion(MapBean map) {
    String id = map.getId();
    MapVersion mapVersion = new MapVersion();
    mapVersion.setHidden(true);
    mapVersion.setId(map.getId());
    fafApiAccessor.updateMapVersion(id, mapVersion);
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Void> unRankMapVersion(MapBean map) {
    String id = map.getId();
    MapVersion mapVersion = new MapVersion();
    mapVersion.setRanked(false);
    mapVersion.setId(map.getId());
    fafApiAccessor.updateMapVersion(id, mapVersion);
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public CompletableFuture<Void> unhideReplay(Integer gameId) {
    String id = String.valueOf(gameId);
    Game game = new Game();
    game.setId(id);
    game.setReplayHidden(false);
    fafApiAccessor.updateReplay(id, game);
    return CompletableFuture.completedFuture(null);
  }

  @Async
  public void uploadReplayToTada(Integer replayId) {
    fafServerAccessor.uploadReplayToTada(replayId);
  }

  @Async
  public void banPlayer(int playerId, int duration, PeriodType periodType, String reason) {
    fafServerAccessor.banPlayer(playerId, duration, periodType, reason);
  }

  @Async
  public void closePlayersGame(int playerId) {
    fafServerAccessor.closePlayersGame(playerId);
  }

  @Async
  public void closePlayersLobby(int playerId) {
    fafServerAccessor.closePlayersLobby(playerId);
  }

  @Async
  public void broadcastMessage(String message) {
    fafServerAccessor.broadcastMessage(message);
  }

  @Async
  public void setGalacticWarMap(String galaxyTechnicalName, String planetName, String mapName) {
    fafServerAccessor.setGalacticWarMap(galaxyTechnicalName, planetName, mapName);
  }

  public void tournamentSignup(int tournamentId) {
    fafServerAccessor.tournamentSignup(tournamentId);
  }

  public void tournamentWithdraw(int tournamentId) {
    fafServerAccessor.tournamentWithdraw(tournamentId);
  }

  public void tournamentCheckIn(int tournamentId) {
    fafServerAccessor.tournamentCheckIn(tournamentId);
  }

  public java.util.List<com.faforever.client.api.dto.MapPool> getMapPools() {
    return fafApiAccessor.getMapPools();
  }

  public void tournamentCreate(com.faforever.client.remote.domain.TournamentCreateMessage message) {
    fafServerAccessor.tournamentCreate(message);
  }

  public void tournamentStart(int tournamentId) {
    fafServerAccessor.tournamentStart(tournamentId);
  }

  public void tournamentCancel(int tournamentId) {
    fafServerAccessor.tournamentCancel(tournamentId);
  }

  public void tournamentEdit(com.faforever.client.remote.domain.TournamentEditMessage message) {
    fafServerAccessor.tournamentEdit(message);
  }

  public void tournamentTeamCreate(int tournamentId, String name) {
    fafServerAccessor.tournamentTeamCreate(tournamentId, name);
  }

  public void tournamentTeamInvite(int teamId, int inviteeId) {
    fafServerAccessor.tournamentTeamInvite(teamId, inviteeId);
  }

  public void tournamentTeamAcceptInvite(int inviteId) {
    fafServerAccessor.tournamentTeamAcceptInvite(inviteId);
  }

  public void tournamentTeamDeclineInvite(int inviteId) {
    fafServerAccessor.tournamentTeamDeclineInvite(inviteId);
  }

  public void tournamentTeamLeave(int teamId) {
    fafServerAccessor.tournamentTeamLeave(teamId);
  }

  public void tournamentTeamRemoveMember(int teamId, int targetPlayerId) {
    fafServerAccessor.tournamentTeamRemoveMember(teamId, targetPlayerId);
  }

  public void tournamentTeamDisband(int teamId) {
    fafServerAccessor.tournamentTeamDisband(teamId);
  }

  // tournamentTeamList removed — reads go through the API now.

  @Async
  public CompletableFuture<List<TutorialCategory>> getTutorialCategories() {
    return CompletableFuture.completedFuture(fafApiAccessor.getTutorialCategories().stream()
        .map(TutorialCategory::fromDto)
        .collect(Collectors.toList())
    );
  }

  public List<String> getLocalIps() { return fafServerAccessor.getLocalIps(); }

  public void setGamePassword(String password) { fafServerAccessor.setGamePassword(password); }

  public void setGameMapDetails(String mapName, String hpiArchive, String crc) {
    fafServerAccessor.setGameMapDetails(mapName, hpiArchive, crc);
  }

  public void setReservedSlotsEnabled(boolean enabled) {
    fafServerAccessor.setReservedSlotsEnabled(enabled);
  }

  public void setReservedPlayers(List<Integer> playerIds) {
    fafServerAccessor.setReservedPlayers(playerIds);
  }

  public void setPinnedTeams(List<Integer> playerIds, List<Integer> teams) {
    fafServerAccessor.setPinnedTeams(playerIds, teams);
  }

  /** This player's start-position role request (0..4), or null to clear. */
  public void setPositionRequest(Integer position) {
    fafServerAccessor.setPositionRequest(position);
  }

  /** Host toggle: enable/disable start-position preselection for this game. */
  public void setFixedPositionsEnabled(boolean enabled) {
    fafServerAccessor.setFixedPositionsEnabled(enabled);
  }

  public void leaveAndReserve() {
    fafServerAccessor.leaveAndReserve();
  }

  public void cancelReservation() {
    fafServerAccessor.cancelReservation();
  }

  public void requestGameAccess(int gameId) {
    fafServerAccessor.requestGameAccess(gameId);
  }

  public void dismissJoinRequest(int playerId) {
    fafServerAccessor.dismissJoinRequest(playerId);
  }

  public String getApiAccessToken() {
    return fafApiAccessor.getAccessToken();
  }
}
