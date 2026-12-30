package com.faforever.client.fa.oa;

import com.faforever.client.fa.oa.OaProfileInstaller.Outcome;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.update.ClientConfiguration;
import com.google.gson.Gson;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class OaProfileInstallerTest {

  private static final List<String> SUPPORTED = List.of("tacc", "tavmod", "taesc", "tazero", "tamayhem", "tatw");

  @Rule
  public TemporaryFolder temp = new TemporaryFolder();

  private final PreferencesService preferencesService = mock(PreferencesService.class);
  private final OaProfileInstaller installer = new OaProfileInstaller(preferencesService);
  private int downloads;

  @Test
  public void everySupportedModHasABundledProfile() {
    for (String mod : SUPPORTED) {
      String profile = installer.bundledProfile(mod).orElseThrow(() -> new AssertionError("no profile for " + mod));
      assertThat(mod, profile, startsWith(OaProfileInstaller.MANAGED_MARKER));
      assertThat(mod, profile, containsString("\noamod: 1\n"));
      assertThat(mod, profile, containsString("\nhacks:\n"));
    }
  }

  @Test
  public void profilesArePlainLfUtf8ThatOaCanRead() {
    // OA refuses a byte order mark and tabs in indentation (oamod-standard.md section 3.3)
    for (String mod : SUPPORTED) {
      String profile = installer.bundledProfile(mod).orElseThrow();
      assertThat(mod, profile.startsWith("﻿"), is(false));
      assertThat(mod, profile.contains("\r"), is(false));
      assertThat(mod, profile.contains("\t"), is(false));
      assertThat(mod, profile.getBytes(StandardCharsets.UTF_8).length < 256 * 1024, is(true));
    }
  }

  @Test
  public void theNetworkVersionIsWhatTheModsProfileSays() throws IOException {
    Path emptyDir = temp.newFolder("empty").toPath();
    assertThat(installer.networkVersion("tacc", emptyDir).orElseThrow(), is("3.1"));
    assertThat(installer.networkVersion("ladder1v1", emptyDir).orElseThrow(), is("3.1"));
    assertThat(installer.networkVersion("tavmod", emptyDir).orElseThrow(), is("4.8"));
    assertThat(installer.networkVersion("taesc", emptyDir).orElseThrow(), is("10.3"));
    assertThat(installer.networkVersion("tamayhem", emptyDir).orElseThrow(), is("11.3"));
    assertThat(installer.networkVersion("tatw", emptyDir).orElseThrow(), is("2.0"));
    assertThat(installer.networkVersion("nosuchmod", emptyDir).isPresent(), is(false));
  }

  @Test
  public void ladderAndTaccShareTheSameInstallAndSoTheSameProfile() {
    assertThat(installer.bundledProfile("ladder1v1"), is(installer.bundledProfile("tacc")));
  }

  @Test
  public void aModWithoutAProfilePlaysAsBase31c() throws IOException {
    assertThat(installer.bundledProfile("coop").isPresent(), is(false));
    assertThat(installer.ensureInstalled("coop", temp.newFolder("coop").toPath(), true), is(Outcome.NO_PROFILE));
    assertThat(Files.exists(temp.getRoot().toPath().resolve("coop").resolve("oamod.yaml")), is(false));
  }

  @Test
  public void installsThenLeavesItAlone() throws IOException {
    Path dir = temp.newFolder("prota").toPath();

    assertThat(installer.ensureInstalled("tavmod", dir, true), is(Outcome.INSTALLED));
    assertThat(Files.readString(dir.resolve("oamod.yaml")), is(installer.bundledProfile("tavmod").orElseThrow()));
    assertThat(installer.ensureInstalled("tavmod", dir, true), is(Outcome.UNCHANGED));
    try (var files = Files.list(dir)) {
      assertThat("no temp files are left behind", files.count(), is(1L));
    }
  }

  @Test
  public void replacesAnOlderProfileTheClientWrote() throws IOException {
    Path dir = temp.newFolder("esc").toPath();
    Files.writeString(dir.resolve("oamod.yaml"), OaProfileInstaller.MANAGED_MARKER + " v0\noamod: 1\n");

    assertThat(installer.ensureInstalled("taesc", dir, true), is(Outcome.INSTALLED));

    assertThat(Files.readString(dir.resolve("oamod.yaml")), is(installer.bundledProfile("taesc").orElseThrow()));
  }

  @Test
  public void neverOverwritesAProfileSomeoneElseWrote() throws IOException {
    Path dir = temp.newFolder("mine").toPath();
    String mine = "oamod: 1\nid: my-own-mod\n";
    Files.writeString(dir.resolve("oamod.yaml"), mine);

    assertThat(installer.ensureInstalled("tavmod", dir, true), is(Outcome.FOREIGN_PROFILE_KEPT));

    assertThat(Files.readString(dir.resolve("oamod.yaml")), is(mine));
    assertThat(Files.readString(dir.resolve("oamod.yaml")), not(startsWith(OaProfileInstaller.MANAGED_MARKER)));
  }

  private static final String SERVED = "oamod: 1\nid: taf\nidentity:\n  network-version: [10, 4]\n";

  private static String sha256(String text) throws Exception {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
  }

  /** The configuration names a profile for the mod with the hash of {@code expected}; the download yields {@code actual}. */
  private void serve(String mod, String expected, String actual) throws Exception {
    when(preferencesService.getCacheDirectory()).thenReturn(temp.getRoot().toPath().resolve("cache"));
    String json = "{\"openAnnihilation\": {\"mods\": [{\"modTechnical\": \"" + mod + "\", \"support\": \"MIXED\","
        + "\"profile\": {\"url\": \"https://example.invalid/p.yaml\", \"sha256\": \"" + sha256(expected) + "\"}}]}}";
    when(preferencesService.getClientRemoteConfiguration()).thenReturn(new Gson().fromJson(json, ClientConfiguration.class));
    installer.downloader = (url, destination) -> {
      downloads++;
      if (actual == null) {
        throw new IOException("offline");
      }
      Files.writeString(destination, actual);
      try {
        return sha256(actual);
      } catch (Exception e) {
        throw new IOException(e);
      }
    };
  }

  @Test
  public void theServedProfileReplacesTheBundledOneAndItsNetworkVersion() throws Exception {
    Path dir = temp.newFolder("served").toPath();
    installer.ensureInstalled("taesc", dir, true);
    serve("taesc", SERVED, SERVED);

    assertThat(installer.ensureInstalled("taesc", dir, true), is(Outcome.INSTALLED));

    assertThat(Files.readString(dir.resolve("oamod.yaml")), is(OaProfileInstaller.MANAGED_MARKER + "\n" + SERVED));
    assertThat(installer.networkVersion("taesc", dir).orElseThrow(), is("10.4"));
    assertThat(installer.ensureInstalled("taesc", dir, true), is(Outcome.UNCHANGED));
    assertThat("the second launch uses the cache", downloads, is(1));
  }

  @Test
  public void aServedProfileIsReplacedByTheNextOne() throws Exception {
    Path dir = temp.newFolder("next").toPath();
    serve("taesc", SERVED, SERVED);
    installer.ensureInstalled("taesc", dir, true);
    String next = SERVED.replace("10, 4", "10, 5");
    serve("taesc", next, next);

    assertThat(installer.ensureInstalled("taesc", dir, true), is(Outcome.INSTALLED));
    assertThat(installer.networkVersion("taesc", dir).orElseThrow(), is("10.5"));
  }

  @Test
  public void aDamagedCachedProfileIsDownloadedAgain() throws Exception {
    Path dir = temp.newFolder("damaged").toPath();
    serve("taesc", SERVED, SERVED);
    installer.ensureInstalled("taesc", dir, true);
    Files.writeString(temp.getRoot().toPath().resolve("cache/oa-profiles/" + sha256(SERVED) + ".yaml"), "oamod: ");

    assertThat(installer.ensureInstalled("taesc", dir, true), is(Outcome.UNCHANGED));
    assertThat(downloads, is(2));
  }

  @Test
  public void ladderUsesTheProfileServedForTacc() throws Exception {
    Path dir = temp.newFolder("ladder").toPath();
    serve("tacc", SERVED, SERVED);

    installer.ensureInstalled("ladder1v1", dir, true);

    assertThat(Files.readString(dir.resolve("oamod.yaml")), containsString("network-version: [10, 4]"));
  }

  @Test
  public void aMultiplayerGameRefusesToStartWithoutTheServedProfile() throws Exception {
    Path dir = temp.newFolder("strict").toPath();
    serve("taesc", SERVED, null);
    assertThrows(IOException.class, () -> installer.ensureInstalled("taesc", dir, true));

    serve("taesc", SERVED, "tampered");
    assertThrows(IOException.class, () -> installer.ensureInstalled("taesc", dir, true));

    assertThat(Files.exists(dir.resolve("oamod.yaml")), is(false));
    try (var cached = Files.list(temp.getRoot().toPath().resolve("cache/oa-profiles"))) {
      assertThat("nothing unverified is kept", cached.count(), is(0L));
    }
  }

  @Test
  public void offlinePlayFallsBackToTheBundledProfile() throws Exception {
    Path dir = temp.newFolder("offline").toPath();
    serve("taesc", SERVED, null);

    assertThat(installer.ensureInstalled("taesc", dir, false), is(Outcome.INSTALLED));
    assertThat(Files.readString(dir.resolve("oamod.yaml")), is(installer.bundledProfile("taesc").orElseThrow()));
  }

  @Test
  public void aServedProfileNeverReplacesSomeoneElses() throws Exception {
    Path dir = temp.newFolder("theirs").toPath();
    Files.writeString(dir.resolve("oamod.yaml"), "oamod: 1\nid: my-own-mod\n");
    serve("taesc", SERVED, SERVED);

    assertThat(installer.ensureInstalled("taesc", dir, true), is(Outcome.FOREIGN_PROFILE_KEPT));
    assertThat(installer.networkVersion("taesc", dir).orElseThrow(), is("10.3"));
    assertThat(downloads, is(0));
  }
}
