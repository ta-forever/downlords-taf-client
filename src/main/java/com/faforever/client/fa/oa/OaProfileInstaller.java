package com.faforever.client.fa.oa;

import com.faforever.client.game.KnownFeaturedMod;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.update.ClientConfiguration.OaMod;
import com.faforever.client.update.ClientConfiguration.OaProfile;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Puts the mod's Open Annihilation profile ({@code oamod.yaml}) into its install folder before OA runs there
 * (OPEN_ANNIHILATION_INTEGRATION.md section 2.2, OA_PROFILES.md).
 *
 * <p>The server names each mod's current profile in dfc-config.json ({@code openAnnihilation.mods[].profile}), so a new
 * mod version needs no client release. It is downloaded once and kept in the cache directory under its sha256. A mod
 * without one uses the profile that ships inside the client ({@code /oa/profiles/<mod>.yaml}, generated from
 * tadr-ddraw's per-mod configs).
 *
 * <p>A folder holds one profile at most; a copy the client wrote earlier is replaced, but a file someone else wrote is
 * never touched. TotalA.exe ignores the file, so the folder keeps working for the Cavedog engine.
 */
@Slf4j
@Service
public class OaProfileInstaller {

  public static final String PROFILE_FILE = "oamod.yaml";
  /** First line of every profile the client installs; it overwrites only files that start with it. */
  public static final String MANAGED_MARKER = "# taf-client-managed oa-profile";

  public enum Outcome {
    /** The mod has neither a served nor a bundled profile: OA plays it as 3.1c. */
    NO_PROFILE,
    /** The folder already held the current profile. */
    UNCHANGED,
    /** The profile was written, or replaced an older one the client had written. */
    INSTALLED,
    /** The folder holds a profile the client did not write; it was left alone. */
    FOREIGN_PROFILE_KEPT
  }

  private static final Pattern NETWORK_VERSION =
      Pattern.compile("^\\s*network-version:\\s*\\[\\s*(\\d+)\\s*,\\s*(\\d+)\\s*]", Pattern.MULTILINE);

  /** Streams a URL to a file and returns its lower-case hex sha256; replaceable by tests. */
  interface Downloader {
    String download(URL url, Path destination) throws IOException;
  }

  private final PreferencesService preferencesService;
  Downloader downloader = OaInstallationService::download;

  public OaProfileInstaller(PreferencesService preferencesService) {
    this.preferencesService = preferencesService;
  }

  /** The bundled profile for a featured mod; {@code ladder1v1} shares {@code tacc}'s install, so its profile. */
  public Optional<String> bundledProfile(String modTechnical) {
    String base = baseGameName(modTechnical);
    try (InputStream in = OaProfileInstaller.class.getResourceAsStream("/oa/profiles/" + base + ".yaml")) {
      if (in == null) {
        return Optional.empty();
      }
      return Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
    } catch (IOException e) {
      log.warn("Could not read the bundled Open Annihilation profile for {}", modTechnical, e);
      return Optional.empty();
    }
  }

  /** The profile the server names for the mod's install folder, if it names a usable one. */
  private Optional<OaProfile> servedProfile(String modTechnical) {
    String base = baseGameName(modTechnical);
    Optional<OaProfile> profile = OaPolicy.forMod(preferencesService.getClientRemoteConfiguration(), base)
        .map(OaMod::getProfile);
    if (profile.isPresent()
        && (profile.get().getUrl() == null || profile.get().getSha256() == null || profile.get().getSha256().isBlank())) {
      log.warn("Ignoring the served Open Annihilation profile for {}: it needs a url and a sha256", base);
      return Optional.empty();
    }
    return profile;
  }

  /** The served profile's text, from the cache if it is there intact, else downloaded. */
  private String fetch(OaProfile profile) throws IOException {
    String sha256 = profile.getSha256().trim().toLowerCase();
    if (!sha256.matches("[0-9a-f]{64}")) {
      throw new IOException("not a sha256: " + sha256);
    }
    Path cacheDir = preferencesService.getCacheDirectory().resolve("oa-profiles");
    Path cached = cacheDir.resolve(sha256 + ".yaml");
    if (Files.isRegularFile(cached)) {
      byte[] bytes = Files.readAllBytes(cached);
      if (sha256.equals(sha256(bytes))) {
        return new String(bytes, StandardCharsets.UTF_8);
      }
      log.warn("{} is damaged; downloading it again", cached);
    }
    Files.createDirectories(cacheDir);
    Path temp = Files.createTempFile(cacheDir, sha256, ".tmp");
    try {
      String actual = downloader.download(profile.getUrl(), temp);
      if (!sha256.equalsIgnoreCase(actual)) {
        throw new IOException("sha256 of " + profile.getUrl() + " is " + actual + ", expected " + sha256);
      }
      Files.move(temp, cached, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
    return Files.readString(cached, StandardCharsets.UTF_8);
  }

  private static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** The profile the mod should run with now; always starts with {@link #MANAGED_MARKER}. */
  private Optional<String> currentProfile(String modTechnical, boolean multiplayer) throws IOException {
    Optional<OaProfile> served = servedProfile(modTechnical);
    if (served.isEmpty()) {
      return bundledProfile(modTechnical);
    }
    try {
      String profile = fetch(served.get());
      // without the marker the next update would take it for somebody else's file and keep it forever
      return Optional.of(profile.startsWith(MANAGED_MARKER) ? profile : MANAGED_MARKER + "\n" + profile);
    } catch (IOException e) {
      if (multiplayer) {
        // the other players have the served rules: playing by the bundled ones would silently diverge from them
        throw new IOException("Could not get the current Open Annihilation profile for " + modTechnical + ": "
            + e.getMessage(), e);
      }
      log.warn("Could not get the served Open Annihilation profile for {}; using the bundled one", modTechnical, e);
      return bundledProfile(modTechnical);
    }
  }

  /**
   * The multiplayer version ({@code MAJOR.MINOR}) the mod's TotalA.exe announces, which its OA profile repeats as
   * {@code identity.network-version}; 3.1c's {@code 3.1} when the profile leaves it out. It is read from the profile in
   * {@code modDir}, the one OA runs. A profile the client did not write that leaves it out, or a folder without a
   * profile, gets the bundled profile's. Empty when there is no profile at all.
   */
  public Optional<String> networkVersion(String modTechnical, Path modDir) {
    Path file = modDir.resolve(PROFILE_FILE);
    if (Files.isRegularFile(file)) {
      try {
        String installed = Files.readString(file, StandardCharsets.UTF_8);
        Optional<String> version = parseNetworkVersion(installed);
        if (version.isPresent()) {
          return version;
        }
        if (installed.startsWith(MANAGED_MARKER)) {
          return Optional.of("3.1");
        }
      } catch (IOException e) {
        log.warn("Could not read {}", file, e);
      }
    }
    return bundledProfile(modTechnical).map(profile -> parseNetworkVersion(profile).orElse("3.1"));
  }

  private static Optional<String> parseNetworkVersion(String profile) {
    Matcher matcher = NETWORK_VERSION.matcher(profile);
    return matcher.find() ? Optional.of(matcher.group(1) + "." + matcher.group(2)) : Optional.empty();
  }

  /**
   * Puts the mod's current profile into {@code modDir}.
   *
   * @param multiplayer whether other players must have the same rules. If so, failing to get the served profile is an
   *     error; otherwise the bundled one stands in for it.
   */
  public Outcome ensureInstalled(String modTechnical, Path modDir, boolean multiplayer) throws IOException {
    Path target = modDir.resolve(PROFILE_FILE);
    String existing = Files.isRegularFile(target) ? Files.readString(target, StandardCharsets.UTF_8) : null;
    if (existing != null && !existing.startsWith(MANAGED_MARKER)) {
      log.warn("{} holds an {} that the TAF client did not write; keeping it. Delete it to get the TAF profile.",
          modDir, PROFILE_FILE);
      return Outcome.FOREIGN_PROFILE_KEPT;
    }
    Optional<String> profile = currentProfile(modTechnical, multiplayer);
    if (profile.isEmpty()) {
      return Outcome.NO_PROFILE;
    }
    if (profile.get().equals(existing)) {
      return Outcome.UNCHANGED;
    }
    Path temp = Files.createTempFile(modDir, PROFILE_FILE, ".tmp");
    try {
      Files.writeString(temp, profile.get(), StandardCharsets.UTF_8);
      Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
    log.info("Installed the Open Annihilation profile for {} into {}", modTechnical, modDir);
    return Outcome.INSTALLED;
  }

  static String baseGameName(String modTechnical) {
    KnownFeaturedMod known = KnownFeaturedMod.fromString(modTechnical);
    return known != null ? known.getBaseGameName() : modTechnical;
  }
}
