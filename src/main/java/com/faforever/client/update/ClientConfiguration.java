package com.faforever.client.update;

import lombok.Data;

import java.net.URL;
import java.util.List;
import java.util.Map;

@Data
// TODO since this class contains both, update info and configuration, the package 'update' doesn't really fit.
/**
 * A representation of a config file read from the faf server on start up. The file on the server allows to dynamically change settings in the client remotely.
 */
public class ClientConfiguration {
  ReleaseInfo latestRelease;
  List<Integer> recommendedMaps;
  List<Endpoints> endpoints;
  GitHubRepo gitHubRepo;
  List<GameFilesWhitelistEntry> gameFilesWhitelist;
  List<String> defaultChatChannels;
  List<String> allChatChannels;
  AutoBalance autoBalance;
  TrueSkill trueSkill;
  Boolean repairAsymmetricAlliances;
  List<Hotfix> hotfixes;
  OpenAnnihilation openAnnihilation;
  /** Shown above the games in the Play tab, in this order. Absent = none. */
  List<Announcement> announcements;

  /** News listed among the games: a new version of a mod is out, a major tournament is coming up etc. */
  @Data
  public static class Announcement {
    /** The featured mod this is about, by its technical name, eg "taesc". Absent = not about a particular mod. */
    String modTechnical;
    /** Required. */
    String title;
    /** Free plain text, "\n" for line breaks. Optional. */
    String text;
    /** Whether to offer the button that updates the mod. Absent = yes, if there is a mod. */
    Boolean updateButton;
  }

  /**
   * Open Annihilation as an alternative engine (OPEN_ANNIHILATION_INTEGRATION.md §7). The pinned
   * releases and the per-mod policy are served here until the server grows its own tables;
   * an absent section means "no OA support anywhere".
   */
  @Data
  public static class OpenAnnihilation {
    /** Releases TAF will download. GitHub "latest" is never followed. */
    List<OaRelease> releases;
    /** Per-mod policy, keyed by the featured mod's technical name. */
    List<OaMod> mods;
    /** Registries whose Library mods are offered, most important first (Core Prime). Absent = none. */
    List<TrustedRegistry> trustedRegistries;
    /** Library mod ids that are never offered because TAF features them itself, eg escalation, mayhem. */
    List<String> hiddenLibraryMods;
  }

  @Data
  public static class TrustedRegistry {
    /** The registry id OA records, eg "coreprime". */
    String id;
    /** Where the registry's catalogue is downloaded from (no token needed). */
    String catalogueUrl;
  }

  @Data
  public static class OaRelease {
    /** eg "0.7.3" */
    String version;
    /** "windows-x64", "windows-x86", "linux-x86_64", "linux-arm64", "linux-armhf" or "macos-universal" */
    String platform;
    URL url;
    /** Lower-case hex sha256 of the downloaded zip. A release without one is never installed. */
    String sha256;
    /** Path of the executable inside the zip, if not the default for the platform. */
    String executable;
  }

  public enum OaSupport {
    NONE, OA_ONLY, MIXED
  }

  @Data
  public static class OaMod {
    String modTechnical;
    OaSupport support = OaSupport.NONE;
    /** Inclusive bounds on the OA version, eg "0.7.3". Null = unbounded. */
    String minVersion;
    String maxVersion;
    /** Expected {@code --print-profile} sim hash per allowed OA version ("0.7.3" -> hash). Optional. */
    Map<String, String> simHashes;
    /**
     * The mod's current OA profile, so that a new mod version needs no client release. Absent = the client's bundled
     * profile. Mods that share an install folder share one profile: set it on "tacc", not on "ladder1v1".
     */
    OaProfile profile;
  }

  @Data
  public static class OaProfile {
    URL url;
    /** Lower-case hex sha256 of the file at {@link #url}. A profile without one is ignored. */
    String sha256;
  }

  /**
   * The rating system's prior for a player with no rated games, mirroring the lobby server's
   * {@code START_RATING_MEAN} / {@code START_RATING_DEV}. Served remotely so that changing the
   * server-side prior does not need a matching client release — the client's
   * {@code faf-client.true-skill} properties are only the fallback.
   */
  @Data
  public static class TrueSkill {
    /** eg 1500. Null falls back to the client's built-in {@code initialMean} property. */
    Double initialMean;
    /** eg 500. Null falls back to the client's built-in {@code initialStandardDeviation} property. */
    Double initialStandardDeviation;
  }

  @Data
  public static class AutoBalance {
    String metric;   // eg "trueskill"
    Double threshold;// eg 0.8
    Double scale;    // eg 0.03
    /**
     * TrueSkill mean assumed for a player with no rated games, used for team balance only.
     * eg 800. Null falls back to the client's built-in default. See
     * JSkillsRatingService#createUnratedBalancePrior for why this is not the TrueSkill initial mean.
     */
    Double unratedAssumedMean;
  }

  @Data
  public static class GameFilesWhitelistEntry {
    String modTechnical;
    String whitelist; // eg "tdraw.dll:c42d5a5c,ca919ee7;totala.exe:deadbeef"
  }

  @Data
  public static class GitHubRepo {
    /**
     * Api URL to the client GitHub Repo
     */
    private String apiUrl;
  }

  @Data
  public static class Endpoints {
    String name;
    SocketEndpoint lobby;
    SocketEndpoint irc;
    SocketEndpoint liveReplay;
    UrlEndpoint api;
    UrlEndpoint galacticWar;
    List<String> galacticWar2;
  }

  @Data
  public static class SocketEndpoint {
    String host;
    int port;
  }

  @Data
  public static class UrlEndpoint {
    String url;
  }

  @Data
  public static class ReleaseInfo {
    String version;
    String minimumVersion;
    URL windowsUrl;
    URL linuxUrl;
    URL macUrl;
    boolean mandatory;
    String message;
    URL releaseNotesUrl;
  }

  public enum HotfixScope {
    /**
     * Replacement of a binary that ships with the client install (e.g. gpgnet4ta.exe).
     * The whole replacement zip is extracted into the user-writable override directory
     * (~/.faforever/hotfix/bin/) so admin elevation is not required even when the
     * client itself is installed under Program Files.
     */
    CLIENT_BINARY,
    /**
     * Replacement of a single file inside a featured-mod's installed directory
     * (e.g. tdraw.dll or taesc.dll). One specific member of the zip is extracted
     * over the bad on-disk file.
     */
    MOD_FILE
  }

  @Data
  public static class Hotfix {
    /** Stable identifier for this hotfix entry — used for logging and idempotency. */
    String id;
    HotfixScope scope;
    /** Required when scope == MOD_FILE. The featured mod's technical name. */
    String modTechnical;
    /**
     * Per-host-OS platform sub-objects. Keys: "windows", "linux", "mac". The client picks
     * the entry matching the running host OS; if no entry exists, the hotfix is skipped on
     * that OS. Each sub-object contains everything that varies between platforms — target
     * filename (e.g. {@code gpgnet4ta.exe} vs {@code gpgnet4ta}), replacement archive URL
     * and hashes, and the inner-archive member path.
     */
    Map<String, HotfixPlatform> platforms;
    /**
     * If true and the hotfix fails to apply, refuse to launch (mod scope) or refuse to
     * complete startup (client scope). If false, log a warning and continue.
     */
    boolean mandatory;
    /** Optional i18n key (or literal text) for the success/failure toast. */
    String message;
    /** Skip applying when running client version is below this. */
    String minClientVersion;
    /**
     * When the running client version is at or above this, the hotfix is considered
     * obsolete: existing CLIENT_BINARY override is removed so the freshly bundled
     * binary is used. No-op for MOD_FILE.
     */
    String maxClientVersion;
  }

  /**
   * Per-host-OS replacement details for one {@link Hotfix} entry. The archive (zip on
   * Windows, tar.gz on Linux) is auto-detected by magic bytes; the client doesn't trust the
   * URL extension.
   *
   * Hashes are CRC32 (8 lowercase hex chars) to match the format already used by
   * {@link GameFilesWhitelistEntry#whitelist}. CRC32 is purely for integrity/idempotency
   * (catches a corrupted download or a wrong file by accident) and is NOT a security control.
   * Authenticity comes from the detached Ed25519 "{@code <replacementUrl>.sig}" sidecar verified
   * against the public key pinned in the client (see {@link UpdateSignatureVerifier}); every
   * hotfix archive must therefore ship a matching {@code .sig}.
   */
  @Data
  public static class HotfixPlatform {
    /**
     * Filename to check on disk for this OS. CLIENT_BINARY: the bin entrypoint
     * ({@code gpgnet4ta.exe} on Windows, {@code gpgnet4ta} on Linux). MOD_FILE: the on-disk
     * name in the mod's install dir ({@code tdraw.dll} or {@code taesc.dll}).
     */
    String targetFile;
    /** CRC32s (any-match, 8 lowercase hex chars) of the live on-disk file to replace. */
    List<String> badCrc32;
    /** URL of the replacement archive (zip or tar.gz). */
    String replacementUrl;
    /** CRC32 (8 lowercase hex chars) of the downloaded archive — verifies download integrity. */
    String replacementArchiveCrc32;
    /**
     * Path inside the archive of the file whose hash is verified against
     * {@code replacementCrc32}. For CLIENT_BINARY the entire archive is extracted; this
     * names the entrypoint to verify. For MOD_FILE only this member is extracted and dropped
     * over {@code targetFile}.
     */
    String replacementMember;
    /** CRC32 (8 lowercase hex chars) of the extracted member; doubles as idempotency key. */
    String replacementCrc32;
  }
}