package com.faforever.client.fa;

import com.faforever.client.config.ClientProperties;
import com.faforever.client.fa.oa.OaCommands;
import com.faforever.client.fa.oa.OaInstallationService;
import com.faforever.client.fa.oa.OaLaunchServer;
import com.faforever.client.fa.oa.OaProfileInstaller;
import com.faforever.client.library.LibraryCommands;
import com.faforever.client.library.LibraryGameInfo;
import com.faforever.client.library.LibraryLaunchPlan;
import com.faforever.client.library.LibraryService;
import com.faforever.client.os.OsUtils;
import com.faforever.client.player.Player;
import com.faforever.client.preferences.MaxPacketSizeOption;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import com.faforever.client.remote.FafService;
import com.faforever.client.update.Version;
import com.faforever.client.util.LogRedactUtil;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import javax.annotation.PreDestroy;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.Inet4Address;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;
import java.util.stream.Collectors;

/**
 * Knows how to starts/stop Total Annihilation with proper parameters. Downloading maps, mods and updates as well as
 * notifying the server about whether the preferences is running or not is <strong>not</strong> this service's
 * responsibility.
 */
@Lazy
@Service
@RequiredArgsConstructor
public class TotalAnnihilationService {

  private static final Logger logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final PreferencesService preferencesService;

  private final ClientProperties clientProperties;
  private final FafService fafService;
  private final OaInstallationService oaInstallationService;
  private final OaProfileInstaller oaProfileInstaller;
  private final LibraryService libraryService;

  private Process launchServerProcess;
  private boolean launchServerHasUac;
  private int launchServerPort; // the port the next game's gpgnet4ta is told to use: talauncher's, or the Open Annihilation launch server's
  private int talauncherPort; // the gpgnet4ta process listening on this port may have UAC and the only thing it can do is start TotalA.exe
  private int consolePort;      // the gpgnet4ta process listening on this port doesn't need root privileges to do any of its tasks (/quit, /map and all the non UAC stuff related to /launch)
  private OaLaunchServer oaLaunchServer;
  /** What the next Library mod game loads; set by GameService before the launch server is started. */
  private volatile LibraryLaunchPlan libraryPlan;

  /** Tells the next launch of the "oalibrary" pseudo-mod which mod, base game, expansions and map to load. */
  public void setLibraryPlan(LibraryLaunchPlan libraryPlan) {
    this.libraryPlan = libraryPlan;
  }

  /** A joiner's expansions: the host's, without those this player lacks (see {@link LibraryService#expansionsThisPlayerHas}). */
  public java.util.List<String> libraryJoinExpansions(java.util.List<String> hostExpansions) {
    return libraryService.expansionsThisPlayerHas(hostExpansions);
  }
  private Timer launchServerKeepAliveTimer;
  private KeepAliveTimerTask launchServerKeepAliveTimerTask;

  Path getNativeGpgnet4taDir() {
    String nativeDir = System.getProperty("nativeDir", "lib");
    return Paths.get(nativeDir).resolve("bin");
  }

  /**
   * User-writable root directory into which {@link com.faforever.client.update.HotfixService}
   * extracts CLIENT_BINARY hotfix zips. The published gpgnet4ta release archives contain
   * entries under {@code bin/} (gpgnet4ta.exe, talauncher.exe, Qt5Core.dll, …), so unzipping
   * into this root yields {@code <root>/bin/<binary>}. Used as the parallel of the bundled
   * {@code <install>/lib/} root, with {@code bin/} as the binaries subdir.
   */
  public Path getHotfixRoot() {
    return preferencesService.getFafDataDirectory().resolve("hotfix");
  }

  /**
   * User-writable subdirectory whose contents shadow the bundled {@link #getNativeGpgnet4taDir()}.
   * No admin elevation is required to write here even when the client itself lives under
   * Program Files.
   */
  public Path getHotfixBinDir() {
    return getHotfixRoot().resolve("bin");
  }

  /**
   * Resolves a native binary name to either the user-writable hotfix override copy
   * (if present) or the bundled copy. Always returns an absolute path.
   *
   * <p>Snapshot/dev builds always resolve to the bundled copy and ignore any override left
   * behind by a previous release-build run — hotfixes are authored against released versions,
   * so a leftover override could silently downgrade locally-built binaries to a stock release.
   */
  public Path resolveNativeBinary(String name) {
    if (!Version.isSnapshotBuild()) {
      Path override = getHotfixBinDir().resolve(name);
      if (java.nio.file.Files.isRegularFile(override)) {
        return override.toAbsolutePath();
      }
    }
    return getNativeGpgnet4taDir().resolve(name).toAbsolutePath();
  }

  private List<String> getRegisterDplayCommand(String gameMod, Path gamePath, Path gameExe, String gameArgs, int gameId) {
    Path exePath = resolveNativeBinary("talauncher.exe");
    Path logFile = preferencesService.getNewLogFile("registerdplay", gameId);

    List<String> command = new ArrayList<>();
    if (com.sun.jna.Platform.isLinux()) {
      command.add("wine");
    }

    command.addAll(List.of(
        exePath.toAbsolutePath().toString(),
        "--registerdplay",
        "--gamemod", gameMod,
        "--gamepath", gamePath.toString(),
        "--gameexe", gameExe.toString(),
        "--logfile", logFile.toString()
    ));

    if (gameArgs != null && !gameArgs.isEmpty()) {
      command.add("--gameargs");
      command.add(gameArgs);
    }

    return command;
  }

  private List<String> getLaunchServerCommand(int port, boolean uac, int gameGUID) {
    Path exePath = resolveNativeBinary("talauncher.exe");
    Path logFile = preferencesService.getNewLogFile("talauncher", gameGUID);

    List<String> command = new ArrayList<>();
    if (com.sun.jna.Platform.isLinux()) {
      command.add("wine");
    }

    command.addAll(List.of(
        exePath.toAbsolutePath().toString(),
        "--bindport", String.valueOf(port),
        "--logfile", logFile.toString()
    ));

    if (uac) {
      command.add("--uac");
    }

    return command;
  }

  private List<String> getGpgNet4TaCommand(
      String bindAddress, int consolePort, String gameMod, int gameId, Path gamePath, boolean autoLaunch, boolean lockOptions,
      boolean proactiveResend, int maxPacketSize, String gpgNetUrl, String demoCompilerUrl, @Nullable String ircUrl,
      Path logFile, int launchServerPort, boolean isRated, List<String> args, boolean openAnnihilation,
      @Nullable String oaNetworkVersion
  ) {
    Path exePath = resolveNativeBinary(com.sun.jna.Platform.isWindows() ? "gpgnet4ta.exe" : "gpgnet4ta");

    List<String> command = new ArrayList<>();
    command.addAll(List.of(
        exePath.toAbsolutePath().toString(),
        "--lobbybindaddress", bindAddress,
        "--consoleport", String.valueOf(consolePort),
        "--gamemod", gameMod,
        "--gameid", String.valueOf(gameId),
        "--gamepath", gamePath.toString(),
        "--gpgnet", gpgNetUrl,
        "--logfile", logFile.toString(),
        "--launchserverport", String.valueOf(launchServerPort),
        "--democompilerurl", demoCompilerUrl,
        "--democompilertls", String.valueOf(clientProperties.getReplay().isCompilerTls()),
        // if TLS won't connect, gpgnet4ta falls back to the plaintext port
        "--democompilerplainport", String.valueOf(clientProperties.getReplay().getCompilerPlaintextFallbackPort()),
        "--maxpacketsize", String.valueOf(maxPacketSize),
        "--hashendpoint", clientProperties.getApi().getBaseUrl() + "/game/launch_codes",
        "--hashtoken", fafService.getApiAccessToken()
    ));

    if (preferencesService.getClientRemoteConfiguration().getRepairAsymmetricAlliances() != null &&
        preferencesService.getClientRemoteConfiguration().getRepairAsymmetricAlliances()) {
      command.add("--repairAsymmetricAlliances");
    }

    args = args.stream()
        .map(s -> s.startsWith("/") ? "--" + s.substring(1) : s)
        .collect(Collectors.toList());
    command.addAll(args);

    preferencesService.getClientRemoteConfiguration().getGameFilesWhitelist().stream()
        .filter(entry -> entry.getModTechnical().equals(gameMod))
        .filter(entry -> entry.getWhitelist() != null)
        .findFirst()
        .ifPresent(entry -> {
          command.add("--verify");
          command.add(entry.getWhitelist());
        });

    if (openAnnihilation) {
      command.addAll(List.of("--engine", "oa"));
      if (oaNetworkVersion != null) {
        // the multiplayer version the mod's TotalA.exe announces: gpgnet4ta presents an OA host to it as that version
        command.addAll(List.of("--oa-network-version", oaNetworkVersion));
      }
    }

    if (isRated) {
      command.add("--israted");
    }

    if (autoLaunch) {
      command.add("--autolaunch");
    }

    if (lockOptions) {
      command.add("--lockoptions");
    }

    if (proactiveResend) {
      command.add("--proactiveresend");
    }

    if (ircUrl != null && !ircUrl.isEmpty()) {
      command.add("--irc");
      command.add(ircUrl);
    }

    return command;
  }

  private List<String> getTotalACommand(Path totalA) {
    List<String> command = new ArrayList<>();
    if (com.sun.jna.Platform.isLinux()) {
      command.add("wine");
    }
    command.add(totalA.toString());
    return command;
  }

  private List<String> getReplayCommand(String modTechnical, String replayUrlOrPath, String playerName,
                                        Path logFile, int launchServerPort, boolean openAnnihilation) {
    Path exePath = resolveNativeBinary("replayer.exe");

    List<String> command = new ArrayList<>();
    if (com.sun.jna.Platform.isLinux()) {
      command.add("wine");
    }

    command.add(exePath.toAbsolutePath().toString());
    if (!openAnnihilation) {
      // Without --gamemod replayer.exe hosts under TA's standard DirectPlay application GUID, which is
      // the only one Open Annihilation answers to (OPEN_ANNIHILATION_INTEGRATION.md §11, M0.4)
      command.addAll(List.of("--gamemod", modTechnical));
    }
    command.addAll(List.of(
        "--demourl", replayUrlOrPath,
        "--logfile", logFile.toString(),
        "--playername", playerName,
        "--launchserverport", String.valueOf(launchServerPort)
    ));

    if (preferencesService.getPreferences().getSuppressReplayChatEnabled()) {
      command.add("--nochat");
    }

    return command;
  }

  private int getFreeTcpPort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      socket.setReuseAddress(true);
      return socket.getLocalPort();
    }
  }

  public class KeepAliveTimerTask extends TimerTask {
    // server doesn't start until user accepts UAC ... we don't know how long that could be
    // so we won't give up trying unless we've previously had a successful connection to server
    private boolean connectedOnce;
    private int retries;

    public KeepAliveTimerTask() {
      connectedOnce = false;
      retries = 10;
    }

    @Override
    public void run() {
      if (launchServerProcess != null && launchServerProcess.isAlive()) {
        try (Socket socket = new Socket("127.0.0.1", talauncherPort)) {
          socket.setSoTimeout(300);
          socket.getOutputStream().write("/keepalive".getBytes());
          socket.getOutputStream().flush();
          retries = 10;
          connectedOnce = true;
        }
        catch (IOException e) {
          logger.warn("timeout connecting to launch server on port {}", talauncherPort);
          if (connectedOnce) {
            retries--;
          }
        }
      }
      else {
        logger.warn("launch server not alive ...");
        retries--;
      }

      if (retries <= 0) {
        logger.warn("cannot keepalive launch server on port {} ... giving up", talauncherPort);
        launchServerKeepAliveTimer.cancel();
        launchServerProcess.destroyForcibly();
        launchServerProcess = null;
        launchServerKeepAliveTimer = null;
        launchServerKeepAliveTimerTask = null;
      }
    }

  }

  public void sendToConsole(String command) {
    // Redact before logging: /set_hash_api_token carries the user's API access token.
    logger.info("Sending command '{}' to gpgnet4ta console port: {}",
        LogRedactUtil.redactConsoleCommand(command), this.consolePort);
    try (Socket socket = new Socket("127.0.0.1", this.consolePort)) {
      socket.getOutputStream().write(command.getBytes());
      socket.getOutputStream().flush();
    } catch (IOException e) {
      logger.warn("Unable to connect to gpgnet4ta console port");
    }
  }

  // The launch server listens on a tcp port for instructions to invoke TotalA.exe using DirectPlay API.
  // We use a launch server so that we don't have to keep asking over and over again for UAC if user has chosen to launch TA as admin.
  // Instead we start the launch server with UAC and we keep it alive for as long as Downlord's client is open.
  public Process startLaunchServer(String modTechnical, int gameGUID) throws IOException {
    return startLaunchServer(modTechnical, gameGUID, OaLaunchServer.Mode.GAME);
  }

  /**
   * @return the talauncher process, or null when nothing needs supervising: it was already running and
   * healthy, or the mod runs on Open Annihilation, whose launch server lives inside this client
   */
  public Process startLaunchServer(String modTechnical, int gameGUID, OaLaunchServer.Mode oaMode) throws IOException {
    if (isOpenAnnihilation(modTechnical)) {
      startOaLaunchServer(modTechnical, oaMode);
      return null;
    }
    stopOaLaunchServer();
    return startTalauncher(modTechnical, gameGUID);
  }

  private Process startTalauncher(String modTechnical, int gameGUID) throws IOException {
    if (launchServerProcess != null &&
        launchServerKeepAliveTimerTask != null && launchServerKeepAliveTimerTask.retries == 10 &&
        preferencesService.getPreferences().getRequireUacEnabled() == this.launchServerHasUac) {
      logger.info("[startLaunchServer] already started, is healthy and should have required UAC");
      // an Open Annihilation game in between pointed launchServerPort at its own launch server
      this.launchServerPort = this.talauncherPort;
      return null;
    }

    this.talauncherPort = getFreeTcpPort();
    this.launchServerPort = this.talauncherPort;
    this.launchServerHasUac = preferencesService.getPreferences().getRequireUacEnabled();

    if (launchServerKeepAliveTimer != null) {
      launchServerKeepAliveTimer.cancel();
    }
    launchServerKeepAliveTimer = new Timer();
    launchServerKeepAliveTimerTask = new KeepAliveTimerTask();
    launchServerKeepAliveTimer.scheduleAtFixedRate(launchServerKeepAliveTimerTask, 0, 1000);

    logger.info("[startLaunchServer] starting on port {}", this.launchServerPort);
    List<String> startLaunchServerCommand = getLaunchServerCommand(this.launchServerPort, this.launchServerHasUac, gameGUID);
    // Keep cwd at the bundled lib/bin so child processes spawned by relative name
    // (maptool.exe, etc.) are found there — the override dir only contains gpgnet4ta's own
    // bundle. Override binaries still find their own DLLs via Windows DLL-search-order step 1
    // (EXE's own directory).
    this.launchServerProcess = launch(getNativeGpgnet4taDir(), startLaunchServerCommand);
    this.launchServerProcess.onExit().thenRun(() -> launchServerKeepAliveTimer.cancel());
    return this.launchServerProcess;
  }

  /**
   * Tells the Open Annihilation launch server (if one is running) which map the host's launch file names.
   * Does nothing for TotalA.exe mods.
   *
   * @param mapName the map as the TAF lobby announced it
   */
  public void configureOaHost(String modTechnical, String mapName) {
    if (oaLaunchServer != null && isOpenAnnihilation(modTechnical)) {
      oaLaunchServer.setHostMap(mapName);
    }
  }

  /**
   * Changes the map the hosted Library game's OA will be started with.
   *
   * @return false when OA is already running (its map can then only be changed in its battle room)
   */
  public boolean setLibraryHostMap(String mapKey) {
    OaLaunchServer server = oaLaunchServer;
    return server != null && server.setLibraryMapKey(mapKey);
  }

  /** Tells a hosted Library game's launch server whether the host chose fixed start positions (before OA starts). */
  public void setOaFixedPositions(boolean fixed) {
    OaLaunchServer server = oaLaunchServer;
    if (server != null) {
      server.setFixedPositions(fixed);
    }
  }

  /** Whether the game's Open Annihilation process is up (a second OA must not be started beside it). */
  public boolean isOaRunning() {
    OaLaunchServer server = oaLaunchServer;
    return server != null && server.isOaRunning();
  }

  public boolean isOpenAnnihilation(String modTechnical) {
    return preferencesService.isOpenAnnihilation(modTechnical);
  }

  private static String oaArgs(String extraArgs) {
    return com.sun.jna.Platform.isMac() ? withFullScreen(extraArgs) : extraArgs;
  }

  /**
   * Open Annihilation opens in a window on macOS, unlike on Windows. {@code -df} opens it full screen for this run, and
   * Option+Return still switches back. A player who asked for {@code -d} or {@code -df} keeps that choice.
   */
  static String withFullScreen(String extraArgs) {
    if (extraArgs == null || extraArgs.isBlank()) {
      return "-df";
    }
    boolean chosen = Arrays.stream(extraArgs.trim().split("\\s+")).anyMatch(arg -> arg.startsWith("-d"));
    return chosen ? extraArgs : extraArgs + " -df";
  }

  private void startOaLaunchServer(String modTechnical, OaLaunchServer.Mode mode) throws IOException {
    stopOaLaunchServer();
    TotalAnnihilationPrefs prefs = preferencesService.getTotalAnnihilation(modTechnical);
    Path oaExe = oaInstallationService.ensureExecutable(modTechnical).join();
    if (LibraryGameInfo.isLibraryMod(modTechnical)) {
      // A Library mod game uses the player's own OA install and user folder; it needs no TAF mod directory,
      // profile or sim-hash check (versions are not pinned).
      if (libraryPlan == null) {
        throw new IOException("No Library mod was chosen for this game");
      }
      oaLaunchServer = new OaLaunchServer(oaExe, oaArgs(prefs.getOaExtraArgs()),
          gameId -> preferencesService.getNewLogFile("oa", gameId), preferencesService.getFafLogDirectory(), libraryPlan,
          mode);
      this.launchServerPort = oaLaunchServer.start();
      return;
    }
    oaProfileInstaller.ensureInstalled(modTechnical, prefs.getInstalledPath(), mode == OaLaunchServer.Mode.GAME);
    if (mode == OaLaunchServer.Mode.GAME) {
      String problem = oaInstallationService.checkProfile(modTechnical, oaExe, prefs.getInstalledPath());
      if (problem != null) {
        throw new IOException(problem);
      }
    }
    Path farkDir = preferencesService.getFafLogDirectory();
    oaLaunchServer = new OaLaunchServer(oaExe, prefs.getInstalledPath(), oaArgs(prefs.getOaExtraArgs()),
        gameId -> preferencesService.getNewLogFile("oa", gameId), farkDir, mode);
    this.launchServerPort = oaLaunchServer.start();
  }

  @PreDestroy
  void stopOaLaunchServer() {
    if (oaLaunchServer != null) {
      oaLaunchServer.close();
      oaLaunchServer = null;
    }
  }

  public Process startGameOffline(String modTechnical, List<String> args) throws IOException {
    TotalAnnihilationPrefs prefs = preferencesService.getTotalAnnihilation(modTechnical);
    if (isOpenAnnihilation(modTechnical)) {
      Path oaExe = oaInstallationService.ensureExecutable(modTechnical).join();
      oaProfileInstaller.ensureInstalled(modTechnical, prefs.getInstalledPath(), false);
      return launch(prefs.getInstalledPath(), OaCommands.offline(oaExe, prefs.getInstalledPath(),
          true, oaArgs(prefs.getOaExtraArgs())));
    }
    startLaunchServer(modTechnical, 0);

    Path totalA = prefs.getInstalledExePath().getFileName();
    List<String> startGameOfflineCommand = getTotalACommand(totalA);
    startGameOfflineCommand.addAll(Arrays.asList(prefs.getCommandLineOptions().split(" ")));
    return launch(prefs.getInstalledPath(), startGameOfflineCommand);
  }

  public Process startGame(String modTechnical, int uid, @Nullable List<String> additionalArgs, int gpgPort,
                           Player currentPlayer, String demoCompilerUrl, @Nullable String ircUrl, boolean autoLaunch,
                           boolean isRated) throws IOException {
    TotalAnnihilationPrefs prefs = preferencesService.getTotalAnnihilation(modTechnical);
    boolean openAnnihilation = isOpenAnnihilation(modTechnical);
    this.freePort47624(openAnnihilation);
    this.consolePort = getFreeTcpPort();

    if (!openAnnihilation) {
      List<String> registerDplayCommand = getRegisterDplayCommand(prefs.getBaseGameName(), prefs.getInstalledPath(), prefs.getInstalledExePath().getFileName(), prefs.getCommandLineOptions(), uid);
      try {
        this.launch(getNativeGpgnet4taDir(), registerDplayCommand).waitFor();
      } catch (InterruptedException e) {
        logger.warn("Interrupted exception waiting for dplay registration: {}", e.getMessage());
      }
    }

    String loopbackAddress = Inet4Address.getLoopbackAddress().getHostAddress();
    boolean proactiveResend = preferencesService.getPreferences().getProactiveResendEnabled();
    String gpgNetUrl = String.format("%s:%d", loopbackAddress, gpgPort);

    int maxPacketSize = 992;
    if (preferencesService.getPreferences().getMaxPacketSizeOption() == MaxPacketSizeOption.JUMBO) {
      maxPacketSize = 5561;
    }
    else if (preferencesService.getPreferences().getMaxPacketSizeOption() == MaxPacketSizeOption.TINY) {
      maxPacketSize = 498;
    }

    List<String> gpgnet4taCommand = getGpgNet4TaCommand(
        loopbackAddress, this.consolePort, prefs.getBaseGameName(), uid,
        LibraryGameInfo.isLibraryMod(modTechnical) ? libraryService.userFolder() : prefs.getInstalledPath(), autoLaunch,
        false, proactiveResend, maxPacketSize, gpgNetUrl, demoCompilerUrl, ircUrl,
        preferencesService.getNewLogFile("game", uid), this.launchServerPort, isRated, additionalArgs, openAnnihilation,
        openAnnihilation && !LibraryGameInfo.isLibraryMod(modTechnical)
            ? oaProfileInstaller.networkVersion(modTechnical, prefs.getInstalledPath()).orElse(null) : null);

    return launch(getNativeGpgnet4taDir(), gpgnet4taCommand);
  }

  public Process startReplay(String modTechnical, String replayUrlOrPath, Integer replayId, String playerName) throws IOException {
    TotalAnnihilationPrefs prefs = preferencesService.getTotalAnnihilation(modTechnical);
    boolean openAnnihilation = isOpenAnnihilation(modTechnical);

    if (LibraryGameInfo.isLibraryMod(modTechnical) && isLocalDemo(replayUrlOrPath)) {
      // A Library mod's vault replay: OA plays it itself from the player's own install, no TotalA.exe fallback
      if (libraryPlan == null || libraryPlan.modFolder() == null) {
        throw new IOException("No Library mod was chosen for this replay");
      }
      Path oaExe = oaInstallationService.ensureExecutable(modTechnical).join();
      Path demo = Paths.get(replayUrlOrPath);
      String refusal = oaInstallationService.checkDemo(LibraryCommands.withBaseGameDir(
          LibraryCommands.checkDemo(oaExe, libraryPlan.modFolder(), libraryPlan.baseGame(), libraryPlan.expansions(), demo),
          prefs.getOaExtraArgs(), libraryPlan.baseGame()), oaExe);
      if (refusal != null) {
        throw new IOException("Open Annihilation cannot play this replay: " + refusal);
      }
      return launch(oaExe.toAbsolutePath().getParent(), LibraryCommands.withBaseGameDir(
          LibraryCommands.playDemo(oaExe, libraryPlan.modFolder(), libraryPlan.baseGame(), libraryPlan.expansions(), demo,
              prefs.getOaExtraArgs()), prefs.getOaExtraArgs(), libraryPlan.baseGame()));
    }

    if (openAnnihilation && isLocalDemo(replayUrlOrPath)) {
      // A vault/local .tad needs no replayer, no launch server and no DirectPlay: OA plays it itself.
      Path oaExe = oaInstallationService.ensureExecutable(modTechnical).join();
      Path demo = Paths.get(replayUrlOrPath);
      oaProfileInstaller.ensureInstalled(modTechnical, prefs.getInstalledPath(), false);
      String refusal = oaInstallationService.checkDemo(oaExe, prefs.getInstalledPath(), demo);
      if (refusal == null) {
        return launch(prefs.getInstalledPath(), OaCommands.playDemo(oaExe, prefs.getInstalledPath(), demo,
            prefs.getOaExtraArgs()));
      }
      // on macOS there is no TotalA.exe to fall back to
      if (com.sun.jna.Platform.isMac() || !Files.isRegularFile(prefs.getInstalledExePath())) {
        throw new IOException("Open Annihilation cannot play this replay: " + refusal);
      }
      // The mod install also holds a working TotalA.exe: let the Cavedog stack play it
      logger.warn("Open Annihilation refused replay {} ({}); falling back to TotalA.exe", replayId, refusal);
      openAnnihilation = false;
      startTalauncher(modTechnical, replayId);
    }

    this.freePort47624(openAnnihilation);

    // Open Annihilation live watch: replayer.exe hosts the stream, and the launch server that
    // startLaunchServer(.., REPLAY_VIEWER) set up starts OA with --replay-viewer when the replayer
    // asks for a /searchjoin. No DirectPlay registration is needed for OA.
    if (!openAnnihilation) {
      List<String> registerDplayCommand = getRegisterDplayCommand(
          prefs.getBaseGameName(), prefs.getInstalledPath(), prefs.getInstalledExePath().getFileName(),
          prefs.getCommandLineOptions(), replayId);
      try {
        this.launch(getNativeGpgnet4taDir(), registerDplayCommand).waitFor();
      } catch (InterruptedException e) {
        logger.warn("Interrupted exception waiting for dplay registration: {}", e.getMessage());
      }
    }

    List<String> replayCommand = getReplayCommand(modTechnical, replayUrlOrPath, playerName,
        preferencesService.getNewLogFile("replay", replayId), this.launchServerPort, openAnnihilation);

    return launch(getNativeGpgnet4taDir(), replayCommand);
  }

  /** A path to an existing file, as opposed to a live-replay url. */
  public static boolean isLocalDemo(String replayFileOrUrl) {
    try {
      return Files.isRegularFile(Paths.get(replayFileOrUrl));
    } catch (InvalidPathException e) {
      return false; // a url such as taf-live://host:port/1234
    }
  }

  /**
   * Frees the enumeration port. Open Annihilation does not use DirectPlay, so there is no dplaysvr.exe
   * to kill on its behalf; stale gpgnet4ta processes still hold the port.
   */
  private void freePort47624(boolean openAnnihilation) {
    try {
      if (com.sun.jna.Platform.isLinux() || com.sun.jna.Platform.isMac()) {
        for (String executable : openAnnihilation ? List.of("gpgnet4ta") : List.of("dplaysvr.exe", "gpgnet4ta")) {
          ProcessBuilder processBuilder = new ProcessBuilder();
          processBuilder.command(List.of("killall", executable));
          OsUtils.startDiscardingOutput(processBuilder).waitFor();
        }
      } else if (com.sun.jna.Platform.isWindows()) {
        for (String executable : List.of("gpgnet4ta.exe")) {
          ProcessBuilder processBuilder = new ProcessBuilder();
          processBuilder.command(List.of("taskkill", "/F", "/IM", executable));
          OsUtils.startDiscardingOutput(processBuilder).waitFor();
        }
      }
    } catch (InterruptedException e) {
      logger.warn("InterruptedException shutting process: {}", e.getMessage());
    } catch (IOException e) {
      logger.warn("IOException shutting down process: {}", e.getMessage());
    }
  }

  @NotNull
  private Process launch(Path launchWorkingDirectory, List<String> launchCommand) throws IOException {
    ProcessBuilder processBuilder = new ProcessBuilder();
    processBuilder.directory(launchWorkingDirectory.toFile());
    processBuilder.command(launchCommand);

    // Redact before logging: the gpgnet4ta command line carries --hashtoken <api access token>.
    // The ProcessBuilder keeps the real command.
    logger.info("{}", LogRedactUtil.redactCommand(processBuilder.command()));
    return OsUtils.startDiscardingOutput(processBuilder);
  }
}
