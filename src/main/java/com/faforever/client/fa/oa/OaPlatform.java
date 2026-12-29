package com.faforever.client.fa.oa;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Maps the host OS/architecture onto the release asset names used by Open Annihilation
 * ({@code open-annihilation-vX.Y.Z-<platform>.zip}).
 */
public final class OaPlatform {

  private OaPlatform() {
  }

  public static String current() {
    return of(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
  }

  public static String of(String osName, String osArch) {
    String os = osName.toLowerCase(Locale.ROOT);
    String arch = osArch.toLowerCase(Locale.ROOT);
    if (os.contains("win")) {
      // windows-arm64 is "experimental" upstream and is not picked automatically
      return arch.equals("x86") || arch.equals("i386") ? "windows-x86" : "windows-x64";
    }
    if (os.contains("mac") || os.contains("darwin")) {
      return "macos-universal";
    }
    if (arch.contains("aarch64") || arch.equals("arm64")) {
      return "linux-arm64";
    }
    if (arch.startsWith("arm")) {
      return "linux-armhf";
    }
    return "linux-x86_64";
  }

  public static boolean isWindows() {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
  }

  public static boolean isMac() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    return os.contains("mac") || os.contains("darwin");
  }

  /**
   * The executable of {@code path}. On macOS the player can only pick {@code Open Annihilation.app}, a folder, so that
   * stands for the program inside it; any other path is returned as it is.
   */
  public static Path resolveExecutable(Path path) {
    if (path.getFileName() != null && path.getFileName().toString().endsWith(".app") && Files.isDirectory(path)) {
      return path.resolve("Contents").resolve("MacOS").resolve("open-annihilation");
    }
    return path;
  }

  /** File name of the OA executable inside a release zip. */
  public static String executableName(String platform) {
    if (platform.startsWith("windows")) {
      return "open-annihilation.exe";
    }
    return "open-annihilation";
  }
}
