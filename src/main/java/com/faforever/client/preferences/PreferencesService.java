package com.faforever.client.preferences;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import com.faforever.client.config.ClientProperties;
import com.faforever.client.fx.JavaFxUtil;
import com.faforever.client.game.Faction;
import com.faforever.client.preferences.gson.ColorTypeAdapter;
import com.faforever.client.preferences.gson.ExcludeFieldsWithExcludeAnnotationStrategy;
import com.faforever.client.preferences.gson.PathTypeAdapter;
import com.faforever.client.preferences.gson.PropertyTypeAdapter;
import com.faforever.client.remote.gson.FactionTypeAdapter;
import com.faforever.client.remote.gson.HttpCookieTypeAdapter;
import com.faforever.client.update.ClientConfiguration;
import com.faforever.client.util.Assert;
import com.github.nocatch.NoCatch.NoCatchRunnable;
import com.github.nocatch.NoCatchException;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.jna.platform.win32.Shell32Util;
import com.sun.jna.platform.win32.ShlObj;
import javafx.application.Platform;
import javafx.beans.property.Property;
import javafx.collections.ObservableList;
import javafx.collections.ObservableMap;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonType;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import lombok.Getter;
import lombok.SneakyThrows;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.bridge.SLF4JBridgeHandler;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.github.nocatch.NoCatch.noCatch;

@Lazy
@Service
public class PreferencesService implements InitializingBean {

  /**
   * Points to the FAF data directory where log files, config files and others are held. The returned value varies
   * depending on the operating system.
   */
  protected static final Path TAF_DATA_DIRECTORY;
  private static final Logger logger;
  private static final long STORE_DELAY = 1000;
  private static final Charset CHARSET = StandardCharsets.UTF_8;
  private static final String PREFS_FILE_NAME = "client.prefs";
  private static final String APP_DATA_SUB_FOLDER = "Total Annihilation Forever";
  private static final String USER_HOME_SUB_FOLDER = ".taforever";
  private static final String REPLAYS_SUB_FOLDER = "replays";
  private static final String CORRUPTED_REPLAYS_SUB_FOLDER = "corrupt";
  private static final String CACHE_SUB_FOLDER = "cache";
  private static final String FEATURED_MOD_CACHE_SUB_FOLDER = "featured_mod";
  private static final String CACHE_STYLESHEETS_SUB_FOLDER = Paths.get(CACHE_SUB_FOLDER, "stylesheets").toString();
  private static final Path CACHE_DIRECTORY;
  private static final int NUMBER_GAME_LOGS_STORED = 10;
  private static final Path FEATURED_MOD_CACHE_PATH;

  static {
    if (com.sun.jna.Platform.isWindows()) {
      TAF_DATA_DIRECTORY = Paths.get(Shell32Util.getFolderPath(ShlObj.CSIDL_COMMON_APPDATA), "TAForever");
    } else {
      TAF_DATA_DIRECTORY = Paths.get(System.getProperty("user.home")).resolve(USER_HOME_SUB_FOLDER);
    }
    CACHE_DIRECTORY = TAF_DATA_DIRECTORY.resolve(CACHE_SUB_FOLDER);
    FEATURED_MOD_CACHE_PATH = CACHE_DIRECTORY.resolve(FEATURED_MOD_CACHE_SUB_FOLDER);

    System.setProperty("logging.file.name", PreferencesService.TAF_DATA_DIRECTORY
        .resolve("logs")
        .resolve("client.log")
        .toString());
    // duplicated, see getFafLogDirectory; make getFafLogDirectory or log dir static?

    System.setProperty("ICE_ADVANCED_LOG", PreferencesService.TAF_DATA_DIRECTORY
        .resolve("logs/iceAdapterLogs")
        .resolve("advanced-ice-adapter.log")
        .toString());
    // duplicated, see getIceAdapterLogDirectory; make getIceAdapterLogDirectory or ice log dir static?

    SLF4JBridgeHandler.removeHandlersForRootLogger();
    SLF4JBridgeHandler.install();

    logger = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    logger.debug("Logger initialized");
  }

  private final Path preferencesFilePath;
  private final Gson gson;
  /**
   * @see #storeInBackground()
   */
  private final Timer timer;
  private final Collection<WeakReference<PreferenceUpdateListener>> updateListeners;
  private final ClientProperties clientProperties;
  /** Async holder for the remote client config. The fetch is kicked off
   *  in the constructor; readers go through {@link #getClientRemoteConfiguration()}
   *  which blocks on completion. afterPropertiesSet uses a non-blocking
   *  fallback so Spring boot doesn't wait. */
  private final java.util.concurrent.CompletableFuture<ClientConfiguration> clientRemoteConfigurationFuture;

  /** Public getter for the remote config. Blocks the calling thread until
   *  the async fetch completes (typically already done by the time any
   *  user-facing code paths run, since the fetch starts at Spring boot).
   *  Returns null on fetch failure — callers should null-check (matches
   *  the old behaviour when the synchronous fetch threw on network error). */
  public ClientConfiguration getClientRemoteConfiguration() {
    try {
      return clientRemoteConfigurationFuture.join();
    } catch (Exception e) {
      logger.warn("Failed to fetch remote client configuration", e);
      return null;
    }
  }

  private Preferences preferences;
  private TimerTask storeInBackgroundTask;

  public PreferencesService(ClientProperties clientProperties) {
    this.clientProperties = clientProperties;
    updateListeners = new ArrayList<>();
    this.preferencesFilePath = getPreferencesDirectory().resolve(PREFS_FILE_NAME);
    timer = new Timer("PrefTimer", true);
    gson = new GsonBuilder()
        .setPrettyPrinting()
        .addDeserializationExclusionStrategy(new ExcludeFieldsWithExcludeAnnotationStrategy())
        .addSerializationExclusionStrategy(new ExcludeFieldsWithExcludeAnnotationStrategy())
        .registerTypeHierarchyAdapter(Property.class, PropertyTypeAdapter.INSTANCE)
        .registerTypeHierarchyAdapter(Path.class, PathTypeAdapter.INSTANCE)
        .registerTypeAdapter(Color.class, new ColorTypeAdapter())
        .registerTypeAdapter(Faction.class, FactionTypeAdapter.INSTANCE)
        .registerTypeAdapter(ObservableMap.class, FactionTypeAdapter.INSTANCE)
        .registerTypeAdapter(java.net.HttpCookie.class, HttpCookieTypeAdapter.INSTANCE)
        .create();

    // Fetch the remote client config off-thread so the constructor returns
    // immediately. Previously this was a synchronous HTTP call that
    // blocked Spring boot for ~1s waiting on the network. For existing
    // users (who already have preferences.json with all chat fields
    // populated), the remote config isn't actually needed during boot,
    // so we don't block on the future in afterPropertiesSet. Only
    // first-time users (no prefs file) wait on it for the default-
    // chat-channels list — see blockingDefaultChatChannels().
    this.clientRemoteConfigurationFuture = java.util.concurrent.CompletableFuture
        .supplyAsync(this::doGetClientRemoteConfiguration);
  }

  public Path getPreferencesDirectory() {
    if (com.sun.jna.Platform.isWindows()) {
      return Paths.get(System.getenv("APPDATA")).resolve(APP_DATA_SUB_FOLDER);
    }
    return Paths.get(System.getProperty("user.home")).resolve(USER_HOME_SUB_FOLDER);
  }

  private List<String> defaultChatChannels(ClientConfiguration clientConfiguration) {
    if (clientConfiguration == null) {
      return List.of("#coreprime");
    }
    else {
      return clientConfiguration.getDefaultChatChannels();
    }
  }

  /**
   * Non-blocking variant for use inside afterPropertiesSet — reads the
   * remote config only if the async fetch is already done, otherwise
   * falls back to the same minimal default ("#coreprime") that
   * defaultChatChannels(null) returns. For existing users (with a
   * populated chat field in their preferences.json), this fallback
   * is unused — ChatPrefs.init only seeds defaults when its own list
   * is null. Keeps boot from blocking on the network.
   */
  private List<String> defaultChatChannelsNonBlocking() {
    if (clientRemoteConfigurationFuture.isDone() && !clientRemoteConfigurationFuture.isCompletedExceptionally()) {
      return defaultChatChannels(clientRemoteConfigurationFuture.join());
    }
    return List.of("#coreprime");
  }

  @Override
  public void afterPropertiesSet() {
    if (Files.exists(preferencesFilePath)) {
      try {
        if (deleteFileIfEmpty()) {
          // Empty/corrupt prefs file: treat like first-time install,
          // block on the remote config to seed the full default channel list.
          preferences = new Preferences(defaultChatChannels(getClientRemoteConfiguration()));
        }
        else {
          readExistingFile(preferencesFilePath);
        }
      } catch (IOException e) {
        logger.error("[afterPropertiesSet(on clientConfigurationFuture): {}", e.getMessage());
      }
    } else {
      // First-time user: only here do we genuinely need the full
      // remote-config default-channel list. Block on the future.
      preferences = new Preferences(defaultChatChannels(getClientRemoteConfiguration()));
    }

    setLoggingLevel();
    JavaFxUtil.addListener(preferences.debugLogEnabledProperty(), (observable, oldValue, newValue) -> setLoggingLevel());
  }

  /**
   * Sometimes, old preferences values are renamed or moved. The purpose of this method is to temporarily perform such
   * migrations.
   */
  private void migratePreferences(Preferences preferences) {

    List<TotalAnnihilationPrefs> taPrefs = preferences.getTotalAnnihilationAllMods();
    Map<String,TotalAnnihilationPrefs> toKeep = new HashMap<>();

    for(TotalAnnihilationPrefs prefs: preferences.getTotalAnnihilationAllMods()) {
      // an Open Annihilation choice counts without an install folder: Library games ("oalibrary") never have one
      boolean installed = prefs.getInstalledExePath() != null && prefs.getCommandLineOptions() != null;
      if (prefs.getBaseGameName() != null && (installed || prefs.isOpenAnnihilation())) {
        prefs.setBaseGameName(prefs.getBaseGameName());
        prefs.setInstalledExePath(prefs.getInstalledExePath());
        prefs.setCommandLineOptions(prefs.getCommandLineOptions());
        toKeep.put(prefs.getBaseGameName(), prefs);
      }
    }

    taPrefs.clear();
    for(Map.Entry<String,TotalAnnihilationPrefs> prefs: toKeep.entrySet()) {
      taPrefs.add(prefs.getValue());
    }

    storeInBackground();
  }

  public static void configureLogging() {
    // Calling this method causes the class to be initialized (static initializers) which in turn causes the logger to initialize.
  }


  /**
   * It may happen that the file is empty when the process is forcibly killed, so remove the file if that happened.
   *
   * @return true if the file was deleted
   */
  private boolean deleteFileIfEmpty() throws IOException {
    if (Files.size(preferencesFilePath) == 0) {
      Files.delete(preferencesFilePath);
      return true;
    }
    return false;
  }

  public Path getFafBinDirectory() {
    return getFafDataDirectory();
  }

  public Path getFafDataDirectory() {
    return TAF_DATA_DIRECTORY;
  }

  public Path getIceAdapterLogDirectory() {
    return getFafLogDirectory().resolve("iceAdapterLogs");
  }

  public Path getPatchReposDirectory() {
    return getFafDataDirectory().resolve("repos");
  }

  private void readExistingFile(Path path) {
    Assert.checkNotNullIllegalState(preferences, "Preferences have already been initialized");

    try (Reader reader = Files.newBufferedReader(path, CHARSET)) {
      logger.debug("Reading preferences file {}", preferencesFilePath.toAbsolutePath());
      preferences = gson.fromJson(reader, Preferences.class);
      // Non-blocking: existing users have chat populated already, so
      // ChatPrefs.init no-ops and the fallback list is never consulted.
      // Avoids waiting on the remote-config fetch during boot.
      preferences.init(defaultChatChannelsNonBlocking());
      migratePreferences(preferences);
    } catch (Exception e) {
      logger.warn("Preferences file " + path.toAbsolutePath() + " could not be read", e);
      CountDownLatch waitForUser = new CountDownLatch(1);
      JavaFxUtil.runLater(() -> {
        Alert errorReading = new Alert(AlertType.ERROR, "Error reading setting. Reset settings? ", ButtonType.YES, ButtonType.CANCEL);
        errorReading.showAndWait();

        if (errorReading.getResult() == ButtonType.YES) {
          try {
            Files.delete(path);
            // Reset path: prefs file was corrupt, treat as fresh install.
            // Block on the remote config to seed the proper default channels.
            preferences = new Preferences(defaultChatChannels(getClientRemoteConfiguration()));
          } catch (Exception ex) {
            logger.error("Error deleting settings file", ex);
            Alert errorDeleting = new Alert(AlertType.ERROR, MessageFormat.format("Error deleting setting. Please delete them yourself. You find them under {} .", preferencesFilePath.toAbsolutePath()), ButtonType.OK);
            errorDeleting.showAndWait();
            // Reset path: prefs file was corrupt, treat as fresh install.
            // Block on the remote config to seed the proper default channels.
            preferences = new Preferences(defaultChatChannels(getClientRemoteConfiguration()));
          }
        }
        else {
          Platform.exit();
        }
        waitForUser.countDown();
      });
      noCatch((NoCatchRunnable) waitForUser::await);
    }
  }

  public Preferences getPreferences() {
    return preferences;
  }

  public void store() {
    Path parent = preferencesFilePath.getParent();
    try {
      if (!Files.exists(parent)) {
        Files.createDirectories(parent);
      }
    } catch (IOException e) {
      logger.warn("Could not create directory " + parent.toAbsolutePath(), e);
      return;
    }

    try (Writer writer = Files.newBufferedWriter(preferencesFilePath, CHARSET)) {
      logger.debug("Writing preferences file {}", preferencesFilePath.toAbsolutePath());
      gson.toJson(preferences, writer);
    } catch (IOException e) {
      logger.warn("Preferences file " + preferencesFilePath.toAbsolutePath() + " could not be written", e);
    }
  }

  /**
   * Stores the preferences in background, with a delay of {@link #STORE_DELAY}. Each subsequent call to this method
   * during that delay causes the delay to be reset. This ensures that the prefs file is written only once if multiple
   * calls occur within a short time.
   */
  public void storeInBackground() {
    if (storeInBackgroundTask != null) {
      storeInBackgroundTask.cancel();
    }

    storeInBackgroundTask = new TimerTask() {
      @Override
      public void run() {
        store();
        ArrayList<WeakReference<PreferenceUpdateListener>> toBeRemoved = new ArrayList<>();
        for (WeakReference<PreferenceUpdateListener> updateListener : updateListeners) {
          PreferenceUpdateListener preferenceUpdateListener = updateListener.get();
          if (preferenceUpdateListener == null) {
            toBeRemoved.add(updateListener);
            continue;
          }
          preferenceUpdateListener.onPreferencesUpdated(preferences);
        }

        for (WeakReference<PreferenceUpdateListener> preferenceUpdateListenerWeakReference : toBeRemoved) {
          updateListeners.remove(preferenceUpdateListenerWeakReference);
        }
      }
    };

    timer.schedule(storeInBackgroundTask, STORE_DELAY);
  }

  /**
   * Adds a listener to be notified whenever the preferences have been updated (that is, stored to file).
   */
  public void addUpdateListener(WeakReference<PreferenceUpdateListener> listener) {
    updateListeners.add(listener);
  }

  public Path getCorruptedReplaysDirectory() {
    return getReplaysDirectory().resolve(CORRUPTED_REPLAYS_SUB_FOLDER);
  }

  public Path getReplaysDirectory() {
    return getFafDataDirectory().resolve(REPLAYS_SUB_FOLDER);
  }

  public Path getCacheDirectory() {
    return CACHE_DIRECTORY;
  }

  public Path getFeaturedModCachePath() {
    return FEATURED_MOD_CACHE_PATH;
  }

  public Path getFafLogDirectory() {
    return getFafDataDirectory().resolve("logs");
  }

  public Path getThemesDirectory() {
    return getFafDataDirectory().resolve("themes");
  }

  public Path getLogFile(String baseFileName, int sequenceNumber) {
    return getFafLogDirectory().resolve(String.format("%s_%d.log", baseFileName, sequenceNumber));
  }

  public Path getNewLogFile(String baseFileName, int sequenceNumber) {
    final Pattern logPattern = Pattern.compile(baseFileName + "(_\\d*)?.log");
    try (Stream<Path> listOfLogFiles = Files.list(getFafLogDirectory())) {
      listOfLogFiles
          .filter(p -> logPattern.matcher(p.getFileName().toString()).matches())
          .sorted(Comparator.comparingLong(p -> ((Path) p).toFile().lastModified()).reversed())
          .skip(NUMBER_GAME_LOGS_STORED - 1)
          .forEach(p -> noCatch(() -> Files.delete(p)));
    } catch (IOException e) {
      logger.error("Could not list log directory.", e);
    } catch (NoCatchException e) {
      logger.error("Could not delete log file");
    }
    return getLogFile(baseFileName, sequenceNumber);
  }

  public Optional<Path> getMostRecentLogFile(String baseFileName) {
    final Pattern LOG_PATTERN = Pattern.compile(baseFileName + "(_\\d*)?.log");
    try (Stream<Path> listOfLogFiles = Files.list(getFafLogDirectory())) {
      return listOfLogFiles
          .filter(p -> LOG_PATTERN.matcher(p.getFileName().toString()).matches()).max(Comparator.comparingLong(p -> p.toFile().lastModified()));
    } catch (IOException e) {
      logger.error("Could not list log directory.", e);
    } catch (NoCatchException e) {
      logger.error("Could not delete log file");
    }
    return Optional.empty();
  }

  public boolean isGameExeValid(Path executablePath) {
    return isGameExeValidWithError(executablePath) == null;
  }

  @SneakyThrows
  public boolean isGameExeValid(String baseGameName) {
    TotalAnnihilationPrefs prefs = preferences.getTotalAnnihilation(baseGameName);
    if (isOpenAnnihilation(baseGameName)) {
      // Open Annihilation needs no TotalA.exe: the install folder only has to exist and be writable
      Path installedPath = prefs.getInstalledPath();
      return installedPath != null && Files.isDirectory(installedPath) && Files.isWritable(installedPath);
    }
    return isGameExeValidWithError(prefs.getInstalledExePath()) == null;
  }

  /// @return null if executablePath is valid. Otherwise a i18n string for indicating the problem to the user
  public String isGameExeValidWithError(Path executablePath) {
    if (executablePath == null) {
      return "gamePath.select.noneChosen";
    }
    else if (!Files.isRegularFile(executablePath)) {
      return "gamePath.select.notRegularFile";
    }
    else if (!Files.isExecutable(executablePath)) {
      return "gamePath.select.notExecutableFile";
    }
    else if (!Files.isWritable(executablePath.getParent())) {
      return "gamePath.select.directoryNotWritable";
    }
    else {
      return null;
    }
  }

  private String sha256OfFile(Path path) throws IOException, NoSuchAlgorithmException {
    byte[] buffer = new byte[4096];
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    BufferedInputStream bis = new BufferedInputStream(new FileInputStream(path.toFile()));
    DigestInputStream digestInputStream = new DigestInputStream(bis, digest);
    while (digestInputStream.read(buffer) > -1) {
    }
    digest = digestInputStream.getMessageDigest();
    digestInputStream.close();
    byte[] sha256 = digest.digest();
    StringBuilder sb = new StringBuilder();
    for (byte b : sha256) {
      sb.append(String.format("%02X", b));
    }
    return sb.toString().toUpperCase();
  }

  public Path getCacheStylesheetsDirectory() {
    return getFafDataDirectory().resolve(CACHE_STYLESHEETS_SUB_FOLDER);
  }

  public Path getLanguagesDirectory() {
    return getFafDataDirectory().resolve("languages");
  }

  boolean warnedUnknownHostException = false;
  private ClientConfiguration doGetClientRemoteConfiguration() {

    try {
      URL url = new URL(clientProperties.getClientConfigUrl());
      HttpURLConnection urlConnection = (HttpURLConnection) url.openConnection();
      urlConnection.setConnectTimeout((int) clientProperties.getClientConfigConnectTimeout().toMillis());

      Reader reader = new InputStreamReader(urlConnection.getInputStream(), StandardCharsets.UTF_8);
      ClientConfiguration clientConfiguration = gson.fromJson(reader, ClientConfiguration.class);
      return clientConfiguration;
    }
    catch(IOException e) {
      if (warnedUnknownHostException == false) {
        warnedUnknownHostException = true;
        CountDownLatch waitForUserInput = new CountDownLatch(1);
        JavaFxUtil.runLater(() -> {
          Alert alert = new Alert(AlertType.ERROR);
          alert.setTitle("Error");
          alert.setHeaderText("Failed to Retrieve Remote Configuration from server.\nPlease check your internet connectivity and DNS settings.");
          alert.setContentText(String.format("%s\n%s", e.getClass(), e.getMessage()));

          Stage alertStage = (Stage) alert.getDialogPane().getScene().getWindow();
          alertStage.setAlwaysOnTop(true);
          alert.initModality(Modality.APPLICATION_MODAL);

          alert.showAndWait();
          waitForUserInput.countDown();

          // Terminate the application after user closes the alert
          Platform.exit();
          System.exit(0);
        });
        noCatch((NoCatchRunnable) waitForUserInput::await);
      }
      return null;
    }
  }

  public void setLoggingLevel() {
    storeInBackground();
    Level targetLogLevel = preferences.isDebugLogEnabled() ? Level.DEBUG : Level.INFO;
    final LoggerContext loggerContext = ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(MethodHandles.lookup().lookupClass())).getLoggerContext();
    loggerContext.getLoggerList()
        .stream()
        .filter(logger -> logger.getName().startsWith("com.faforever"))
        .forEach(logger -> ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(logger.getName())).setLevel(targetLogLevel));

    logger.info("Switching FA Forever logging configuration to {}", targetLogLevel.levelStr);
    if (targetLogLevel == Level.DEBUG) {
      logger.debug("Confirming debug logging");
    }
  }

  public TotalAnnihilationPrefs getTotalAnnihilation(String modTechnical) {
    return preferences.getTotalAnnihilation(modTechnical);
  }

  /**
   * The engine a mod actually runs on: the saved choice, but only while the server still offers Open Annihilation
   * for the mod. The Library umbrella mod is Open Annihilation by definition.
   */
  public boolean isOpenAnnihilation(String modTechnical) {
    TotalAnnihilationPrefs prefs = preferences.getTotalAnnihilation(modTechnical);
    if (com.faforever.client.library.LibraryGameInfo.UMBRELLA_FEATURED_MOD.equals(prefs.getBaseGameName())) {
      return true;
    }
    // Without the server's configuration (still loading, or offline) the player's own choice stands: waiting for
    // it here could block the caller, and falling back to TotalA.exe would break an OA-only install.
    ClientConfiguration configuration = clientRemoteConfigurationFuture.isDone() ? getClientRemoteConfiguration() : null;
    if (configuration == null) {
      return prefs.isOpenAnnihilation();
    }
    return com.faforever.client.fa.oa.OaPolicy.usesOpenAnnihilation(
        configuration, modTechnical, prefs.isOpenAnnihilation());
  }

  /**
   * macOS has neither talauncher.exe nor replayer.exe: a mod can only be played there on Open Annihilation. Refusing
   * early keeps a Mac player out of a battleroom they could never launch from.
   */
  public boolean isUnplayableOnMac(String modTechnical) {
    return com.sun.jna.Platform.isMac() && !isOpenAnnihilation(modTechnical);
  }

  public TotalAnnihilationPrefs setTotalAnnihilation(String modTechnical, Path installedExePath,
                                                     String commandLineOptions, AskAlwaysOrNever autoUpdateEnable) {
    return preferences.setTotalAnnihilation(modTechnical, installedExePath, commandLineOptions, autoUpdateEnable);
  }

  public ObservableList<TotalAnnihilationPrefs> getTotalAnnihilationAllMods() {
    return preferences.getTotalAnnihilationAllMods();
  }
}
