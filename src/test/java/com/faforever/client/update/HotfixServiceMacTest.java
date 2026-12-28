package com.faforever.client.update;

import com.faforever.client.fa.TotalAnnihilationService;
import com.faforever.client.i18n.I18n;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import com.google.gson.Gson;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Repairs of mod files published by TAF, on a macOS build that has no version number. */
@EnabledOnOs(OS.MAC)
class HotfixServiceMacTest {

  private static final String BROKEN = "broken library";
  private static final String FIXED = "repaired library";

  @TempDir
  Path temp;

  private Path modDir;
  private HttpServer server;
  private KeyPair keys;
  private List<String> pinnedBefore;
  private PreferencesService preferencesService;
  private TotalAnnihilationService totalAnnihilationService;
  private HotfixService instance;
  private byte[] archive;
  private byte[] signature;

  @BeforeEach
  void setUp() throws Exception {
    modDir = Files.createDirectories(temp.resolve("mod"));
    Files.writeString(modDir.resolve("taesc.dll"), BROKEN);

    keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    pinnedBefore = UpdateSignatureVerifier.pinnedPublicKeysBase64;
    UpdateSignatureVerifier.pinnedPublicKeysBase64 =
        List.of(Base64.getEncoder().encodeToString(keys.getPublic().getEncoded()));

    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      zip.putNextEntry(new ZipEntry("tdraw.dll"));
      zip.write(FIXED.getBytes(StandardCharsets.UTF_8));
    }
    archive = bytes.toByteArray();
    signature = sign(archive);

    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      byte[] body = exchange.getRequestURI().getPath().endsWith(".sig") ? signature : archive;
      exchange.sendResponseHeaders(200, body.length);
      exchange.getResponseBody().write(body);
      exchange.close();
    });
    server.start();

    preferencesService = mock(PreferencesService.class);
    totalAnnihilationService = mock(TotalAnnihilationService.class);
    TotalAnnihilationPrefs prefs = mock(TotalAnnihilationPrefs.class);
    when(prefs.getInstalledPath()).thenReturn(modDir);
    when(preferencesService.getTotalAnnihilation("taesc")).thenReturn(prefs);
    instance = new HotfixService(preferencesService, totalAnnihilationService,
        mock(NotificationService.class), mock(I18n.class));
  }

  @AfterEach
  void tearDown() {
    server.stop(0);
    UpdateSignatureVerifier.pinnedPublicKeysBase64 = pinnedBefore;
  }

  private byte[] sign(byte[] content) throws Exception {
    Signature signer = Signature.getInstance("Ed25519");
    signer.initSign(keys.getPrivate());
    signer.update(content);
    return Base64.getEncoder().encode(signer.sign());
  }

  private static String crc(byte[] content) {
    CRC32 crc = new CRC32();
    crc.update(content);
    return String.format("%08X", crc.getValue());
  }

  /** As TAF writes them: entries for "windows", none for "mac". */
  private void publish(String targetFile, Map<String, Object> more) {
    Map<String, Object> windows = Map.of(
        "targetFile", targetFile,
        "badCrc32", List.of(crc(BROKEN.getBytes(StandardCharsets.UTF_8))),
        "replacementUrl", "http://127.0.0.1:" + server.getAddress().getPort() + "/fix.zip",
        "replacementArchiveCrc32", crc(archive),
        "replacementMember", "tdraw.dll",
        "replacementCrc32", crc(FIXED.getBytes(StandardCharsets.UTF_8)));
    Map<String, Object> hotfix = new java.util.HashMap<>(Map.of(
        "id", "test", "scope", "MOD_FILE", "modTechnical", "taesc", "mandatory", true,
        "platforms", Map.of("windows", windows)));
    hotfix.putAll(more);
    Gson gson = new Gson();
    ClientConfiguration configuration =
        gson.fromJson(gson.toJson(Map.of("hotfixes", List.of(hotfix))), ClientConfiguration.class);
    when(preferencesService.getClientRemoteConfiguration()).thenReturn(configuration);
  }

  private String modFile() throws Exception {
    return Files.readString(modDir.resolve("taesc.dll"));
  }

  @Test
  void theWindowsRepairIsApplied() throws Exception {
    publish("taesc.dll", Map.of());

    assertTrue(instance.applyModFileHotfixes("taesc"));

    assertEquals(FIXED, modFile());
  }

  @Test
  void aRepairThatTafDidNotSignIsRefused() throws Exception {
    publish("taesc.dll", Map.of());
    signature = sign("something else".getBytes(StandardCharsets.UTF_8));

    assertFalse(instance.applyModFileHotfixes("taesc"));

    assertEquals(BROKEN, modFile());
  }

  @Test
  void nothingIsWrittenOutsideTheModFolder() throws Exception {
    Path outside = temp.resolve("outside.dll");
    Files.writeString(outside, BROKEN);
    publish("../outside.dll", Map.of());

    assertFalse(instance.applyModFileHotfixes("taesc"));

    assertEquals(BROKEN, Files.readString(outside));
  }

  @Test
  void versionLimitsCountFromTheOfficialReleaseThisIsBuiltOn() throws Exception {
    publish("taesc.dll", Map.of("minClientVersion", "2027.1.1"));
    instance.applyModFileHotfixes("taesc");
    assertEquals(BROKEN, modFile());

    publish("taesc.dll", Map.of("maxClientVersion", "2027.1.1"));
    instance.applyModFileHotfixes("taesc");
    assertEquals(FIXED, modFile());
  }

  @Test
  void programsAreNeverReplaced() {
    publish("taesc.dll", Map.of());

    assertTrue(instance.applyClientBinaryHotfixes());

    verifyNoInteractions(totalAnnihilationService);
  }
}
