package com.faforever.client.fa.relay.ice;

import com.faforever.client.config.ClientProperties;
import com.faforever.client.fa.CloseGameEvent;
import com.faforever.client.fa.relay.ConnectToPeerMessage;
import com.faforever.client.fa.relay.DisconnectFromPeerMessage;
import com.faforever.client.fa.relay.GpgClientCommand;
import com.faforever.client.fa.relay.GpgGameMessage;
import com.faforever.client.fa.relay.HostGameMessage;
import com.faforever.client.fa.relay.JoinGameMessage;
import com.faforever.client.fa.relay.LobbyMode;
import com.faforever.client.fa.relay.event.GameFullEvent;
import com.faforever.client.fa.relay.ice.event.GpgGameMessageEvent;
import com.faforever.client.fa.relay.ice.event.IceAdapterStateChanged;
import com.faforever.client.game.KnownFeaturedMod;
import com.faforever.client.os.OsUtils;
import com.faforever.client.player.Player;
import com.faforever.client.player.PlayerService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.remote.FafService;
import com.faforever.client.remote.domain.GameLaunchMessage;
import com.faforever.client.remote.domain.IceServerMessage;
import com.faforever.client.remote.domain.IceServersServerMessage;
import com.google.common.collect.Lists;
import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import com.nbarraille.jjsonrpc.JJsonPeer;
import com.nbarraille.jjsonrpc.TcpClient;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import static java.util.Arrays.asList;

@Component
@Lazy
@Slf4j
@RequiredArgsConstructor
public class IceAdapterImpl implements IceAdapter, InitializingBean, DisposableBean {

  private static final int CONNECTION_ATTEMPTS = 100;
  private static final int CONNECTION_ATTEMPT_DELAY_MILLIS = 200;
  /** How long an adapter that was told to quit may take to exit before it is killed. It normally needs well under 1s. */
  private static final long EXIT_GRACE_MILLIS = 5000;

  private static final Logger advancedLogger = LoggerFactory.getLogger("faf-ice-adapter-advanced");

  private final ApplicationContext applicationContext;
  private final ClientProperties clientProperties;
  private final PlayerService playerService;
  private final EventBus eventBus;
  private final FafService fafService;
  private final PreferencesService preferencesService;

  private final IceAdapterApi iceAdapterProxy = newIceAdapterProxy();
  private CompletableFuture<Integer> iceAdapterClientFuture;
  private volatile Process process;
  private LobbyMode lobbyInitMode;
  private JJsonPeer peer;

  @Override
  public void afterPropertiesSet() {
    eventBus.register(this);
    fafService.addOnMessageListener(JoinGameMessage.class, message -> iceAdapterProxy.joinGame(message.getUsername(), message.getPeerUid()));
    fafService.addOnMessageListener(HostGameMessage.class, message -> iceAdapterProxy.hostGame(message.getMap()));
    fafService.addOnMessageListener(ConnectToPeerMessage.class, message -> iceAdapterProxy.connectToPeer(message.getUsername(), message.getPeerUid(), message.isOffer()));
    fafService.addOnMessageListener(GameLaunchMessage.class, this::updateLobbyModeFromGameInfo);
    fafService.addOnMessageListener(DisconnectFromPeerMessage.class, message -> iceAdapterProxy.disconnectFromPeer(message.getUid()));
    fafService.addOnMessageListener(IceServerMessage.class, message -> iceAdapterProxy.iceMsg(message.getSender(), message.getRecord()));
  }

  /**
   * Converts an incoming ice server message to a list of ice servers
   *
   * @return the resulting list of ice servers, each ice server maps from key (e.g. username, credential, url(s)) ->
   * value where value can can be a string or list of strings
   */
  @SneakyThrows
  private List<Map<String, Object>> toIceServers(List<IceServersServerMessage.IceServer> iceServers) {
    List<Map<String, Object>> result = new LinkedList<>();
    for (IceServersServerMessage.IceServer iceServer : iceServers) {
      Map<String, Object> map = new HashMap<>();
      List<String> urls = new LinkedList<>();
      if (iceServer.getUrl() != null && !iceServer.getUrl().equals("null")) {
        urls.add(iceServer.getUrl());
      }
      if (iceServer.getUrls() != null) {
        urls.addAll(Arrays.asList(iceServer.getUrls()));
      }

      map.put("urls", urls);

      map.put("credential", iceServer.getCredential());
      map.put("credentialType", "token");
      map.put("username", iceServer.getUsername());

      result.add(map);
    }

    return (result);
  }

  @Subscribe
  public void onIceAdapterStateChanged(IceAdapterStateChanged event) {
    switch (event.getNewState()) {
      case "Disconnected":
        if (peer != null) {
          killUnlessExited(process, EXIT_GRACE_MILLIS);
        }
        iceAdapterProxy.quit();
        break;
    }
  }

  @Subscribe
  public void onGpgGameMessage(GpgGameMessageEvent event) {
    GpgGameMessage gpgGameMessage = event.getGpgGameMessage();
    GpgClientCommand command = gpgGameMessage.getCommand();

    if (command == GpgClientCommand.REHOST) {
      //eventBus.post(new RehostRequestEvent());
      log.info("[onGpgGameMessage] REHOST not implemented");
      return;
    }
    if (command == GpgClientCommand.GAME_FULL) {
      eventBus.post(new GameFullEvent());
      return;
    }

    fafService.sendGpgGameMessage(gpgGameMessage);
  }

  @Override
  public CompletableFuture<Integer> start(String playerAlias, int gameId) {
    // Whatever adapter is left belongs to a game that is over. Forget it, so that only its own kill can reach it.
    killUnlessExited(process, EXIT_GRACE_MILLIS);
    process = null;

    iceAdapterClientFuture = new CompletableFuture<>();
    Thread thread = new Thread(() -> {
      String nativeDir = System.getProperty("nativeDir", "lib");

      int adapterPort;
      int gpgPort;
      try (ServerSocket adapterTestSocket = new ServerSocket(0);
           ServerSocket gpgTestSocket = new ServerSocket(0)) {
        adapterPort = adapterTestSocket.getLocalPort();
        gpgPort = gpgTestSocket.getLocalPort();
      } catch (IOException exception) {
        throw new CompletionException("Unable to find open port for ICE and GPG", exception);
      }

      Player currentPlayer = playerService.getCurrentPlayer()
          .orElseThrow(() -> new IllegalStateException("Player has not been set"));

      Path workDirectory = Paths.get(nativeDir).toAbsolutePath();

      List<String> cmd = Lists.newArrayList(
          Paths.get(System.getProperty("java.home")).resolve("bin").resolve(com.sun.jna.Platform.isWindows() ? "java.exe" : "java").toAbsolutePath().toString(),
          "-jar",
          getBinaryName(workDirectory),
          "--id", String.valueOf(currentPlayer.getId()),
          "--login", playerAlias.equals(currentPlayer.getUsername())
              ? playerAlias
              : playerAlias + "/" + currentPlayer.getUsername(),
          "--rpc-port", String.valueOf(adapterPort),
          "--gpgnet-port", String.valueOf(gpgPort)
      );

      int latency = preferencesService.getPreferences().getIceAcceptableLatency();
      if (latency > 0) {
        cmd.add("--acceptable-latency");
        cmd.add(String.valueOf(latency));
      }
      else {
        cmd.add("--ping-count");
        cmd.add("0");
      }

      cmd.add("--game-id");
      cmd.add(String.valueOf(gameId));

      if (preferencesService.getPreferences().getForceRelayEnabled()) {
        cmd.add("--force-relay");
        log.warn("[start] Forcing ice adapter relay connection");
      }

      if (clientProperties.isShowIceAdapterDebugWindow()) {
        cmd.add("--debug-window");
        cmd.add("--info-window");
      }

      try {
        ProcessBuilder processBuilder = new ProcessBuilder();
        processBuilder.directory(workDirectory.toFile());
        processBuilder.command(cmd);
        processBuilder.environment().put("LOG_DIR", preferencesService.getIceAdapterLogDirectory().toAbsolutePath().toString());

        log.info("[start] Starting ICE adapter with command: {}", cmd);
        boolean advancedIceLogEnabled = preferencesService.getPreferences().isAdvancedIceLogEnabled();
        if (advancedIceLogEnabled) {
          advancedLogger.info("\n\n");
        }
        Process adapterProcess = processBuilder.start();
        process = adapterProcess;
        OsUtils.gobbleLines(adapterProcess.getInputStream(), msg -> {
          if (advancedIceLogEnabled) {
            advancedLogger.info(msg);
          }
        });
        OsUtils.gobbleLines(adapterProcess.getErrorStream(), msg -> {
          if (advancedIceLogEnabled) {
            advancedLogger.error(msg);
          }
        });

        IceAdapterCallbacks iceAdapterCallbacks = applicationContext.getBean(IceAdapterCallbacks.class);

        int attempt;
        for (attempt = 0; attempt < CONNECTION_ATTEMPTS; attempt++) {
          try {
            TcpClient tcpClient = new TcpClient("localhost", adapterPort, iceAdapterCallbacks);
            peer = tcpClient.getPeer();
            log.info("[start] Connected to ICE adapter OK after {} attempts", attempt+1);

            setIceServers();
            setLobbyInitMode();
            break;
          } catch (ConnectException e) {
            log.debug("[start] Could not connect to ICE adapter (attempt {}/{})", attempt + 1, CONNECTION_ATTEMPTS);
          }

          // Wait as the socket fails too fast on unix/linux not giving the adapter enough time to start
          try {
            Thread.sleep(CONNECTION_ATTEMPT_DELAY_MILLIS);
          } catch (InterruptedException e) {
            log.warn("[start] Error while waiting for ice adapter", e);
          }
        }
        if (attempt == CONNECTION_ATTEMPTS) {
          log.error("[start] Unable to connect to ICE adapter after {}*{} ms", attempt, CONNECTION_ATTEMPT_DELAY_MILLIS);
          iceAdapterClientFuture.completeExceptionally(new ConnectException(
              String.format("Unable to connect to ICE adapter after %d*%d ms", attempt, CONNECTION_ATTEMPT_DELAY_MILLIS)));
        }

        iceAdapterClientFuture.complete(gpgPort);

        log.debug("[start] waiting for ICE adapter to terminate");
        int exitCode = adapterProcess.waitFor();
        if (exitCode == 0) {
          log.info("[start] ICE adapter terminated normally");
        } else {
          log.warn("[start] ICE adapter terminated with exit code: {}", exitCode);
        }
      } catch (Exception e) {
        iceAdapterClientFuture.completeExceptionally(e);
      }
    });
    thread.setDaemon(true);
    thread.start();

    return iceAdapterClientFuture;
  }

  private String getBinaryName(Path workDirectory) {
    return workDirectory.resolve("faf-ice-adapter.jar").toString();
  }

  private void setIceServers() {
    fafService.getIceServers()
        .thenAccept(iceServers -> iceAdapterProxy.setIceServers(toIceServers(iceServers)))
        .exceptionally(throwable -> {
          log.warn("Could not get ICE servers", throwable);
          return null;
        });
  }

  private void setLobbyInitMode() {
    switch (lobbyInitMode) {
      case DEFAULT_LOBBY:
        iceAdapterProxy.setLobbyInitMode("normal");
        break;
      case AUTO_LOBBY:
        iceAdapterProxy.setLobbyInitMode("auto");
        break;
    }
  }

  private IceAdapterApi newIceAdapterProxy() {
    return (IceAdapterApi) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{IceAdapterApi.class},
        (Object proxy, Method method, Object[] args) -> {
          if ("toString".equals(method.getName())) {
            return "ICE adapter proxy";
          }

          List<Object> argList = args == null ? Collections.emptyList() : asList(args);
          if (peer == null || !peer.isAlive() && !"quit".equals(method.getName())) {
            log.warn("Ignoring call to ICE adapter as we are not connected: {}({})", method.getName(), argList);
            return null;
          }
          log.debug("Calling {}({})", method.getName(), argList);
          if (method.getReturnType() == void.class) {
            peer.sendAsyncRequest(method.getName(), argList, null, true);
            return null;
          } else {
            return peer.sendSyncRequest(method.getName(), argList, true);
          }
        }
    );
  }

  private void updateLobbyModeFromGameInfo(GameLaunchMessage gameLaunchMessage) {
    // TODO: Replace with game type. Needs https://github.com/FAForever/server/issues/685
    if (gameLaunchMessage.getInitMode() != null) {
      lobbyInitMode = gameLaunchMessage.getInitMode();
      return;
    }

    if (KnownFeaturedMod.LADDER_1V1.getTechnicalName().equals(gameLaunchMessage.getMod())) {
      lobbyInitMode = LobbyMode.AUTO_LOBBY;
    } else {
      lobbyInitMode = LobbyMode.DEFAULT_LOBBY;
    }
  }

  @Override
  public void destroy() {
    Thread killer = stopAndKillUnlessExited();
    try {
      // The JVM is about to exit and would take the daemon thread with it
      killer.join(EXIT_GRACE_MILLIS + 1000);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  public void stop() {
    stopAndKillUnlessExited();
  }

  private Thread stopAndKillUnlessExited() {
    // First, so that it happens even if the adapter hangs in a way that makes sending the quit fail
    Thread killer = killUnlessExited(process, EXIT_GRACE_MILLIS);
    Optional.ofNullable(iceAdapterProxy).ifPresent(IceAdapterApi::quit);
    peer = null;
    return killer;
  }

  /**
   * Kills an adapter that does not exit by itself. An adapter can hang while closing its game session; it then lives on
   * and keeps sending ICE offers to the players of the finished game, which makes them drop their connections to us in
   * the next one.
   */
  static Thread killUnlessExited(Process adapterProcess, long graceMillis) {
    Thread thread = new Thread(() -> {
      if (adapterProcess == null) {
        return;
      }
      try {
        if (!adapterProcess.waitFor(graceMillis, TimeUnit.MILLISECONDS)) {
          log.warn("ICE adapter (pid {}) did not exit within {} ms, killing it", adapterProcess.pid(), graceMillis);
          adapterProcess.destroyForcibly();
        }
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }, "ice-adapter-killer");
    thread.setDaemon(true);
    thread.start();
    return thread;
  }

  @Subscribe
  public void onGameCloseRequested(CloseGameEvent event) {
    stop();
  }
}
