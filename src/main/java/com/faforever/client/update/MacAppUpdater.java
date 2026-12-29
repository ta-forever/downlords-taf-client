package com.faforever.client.update;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

/**
 * Replaces the running TAF.app on macOS, where an update is a zip of the whole application instead of an installer.
 * The archive is unpacked and checked next to the application, then a small script swaps the two once this process has
 * ended. The replaced version is kept as "TAF.app.previous" and put back if the new one does not start. Settings live
 * outside the application and are not touched.
 * <p>
 * The caller must have verified the signature of the archive.
 */
@Slf4j
public class MacAppUpdater {

  /** Set by the launcher script of the application, see tools/macos/package.sh. */
  public static final String APP_BUNDLE_PROPERTY = "taf.appBundle";

  static final String APP_NAME = "TAF.app";

  private static final List<String> REQUIRED_FILES = List.of(
      "Contents/Info.plist",
      "Contents/MacOS/TAF",
      "Contents/Resources/java/bin/java",
      "Contents/Resources/native/faf-ice-adapter.jar",
      "Contents/Resources/native/faf-uid",
      "Contents/Resources/native/bin/gpgnet4ta",
      "Contents/Resources/native/bin/maptool"
  );

  /** Present while a freshly installed version has not started yet. */
  private static Path pendingMarker(Path appBundle) {
    return appBundle.resolveSibling(".taf-update-pending");
  }

  /** Tells the update script that this version started, so it keeps it. */
  public static void confirmStartup() {
    String appBundle = System.getProperty(APP_BUNDLE_PROPERTY);
    if (appBundle == null) {
      return;
    }
    try {
      Files.deleteIfExists(pendingMarker(Path.of(appBundle)));
    } catch (IOException e) {
      log.warn("Could not confirm the update", e);
    }
  }

  /**
   * Unpacks the update and starts the script that installs it once this process has ended. Nothing is changed if this
   * throws. The application has to quit afterwards.
   */
  public void install(Path archive) throws IOException {
    String property = System.getProperty(APP_BUNDLE_PROPERTY);
    if (property == null) {
      throw new IOException("Not started from " + APP_NAME + ", it cannot update itself");
    }
    Process script = start(archive, Path.of(property), ProcessHandle.current().pid());
    log.info("Update script started, pid {}", script.pid());
  }

  Process start(Path archive, Path appBundle, long pidToWaitFor) throws IOException {
    checkReplaceable(appBundle);

    // Next to the application so that moving it in place is a rename on the same volume
    Path staging = Files.createTempDirectory(appBundle.getParent(), ".taf-update-");
    try {
      extract(archive, staging);
      Path newBundle = staging.resolve(APP_NAME);
      checkComplete(newBundle);

      Path script = staging.resolve("apply-update.sh");
      try (InputStream in = MacAppUpdater.class.getResourceAsStream("/mac/apply-update.sh")) {
        if (in == null) {
          throw new IOException("Update script is missing from the client");
        }
        Files.copy(in, script, StandardCopyOption.REPLACE_EXISTING);
      }

      return new ProcessBuilder(command(script, pidToWaitFor, appBundle, newBundle))
          .redirectErrorStream(true)
          .redirectOutput(appBundle.resolveSibling(".taf-update.log").toFile())
          .start();
    } catch (IOException | RuntimeException e) {
      deleteRecursively(staging);
      throw e;
    }
  }

  List<String> command(Path script, long pidToWaitFor, Path appBundle, Path newBundle) {
    return new ArrayList<>(List.of("/bin/sh", script.toString(), Long.toString(pidToWaitFor),
        appBundle.toString(), newBundle.toString(), pendingMarker(appBundle).toString()));
  }

  private void checkReplaceable(Path appBundle) throws IOException {
    if (!appBundle.isAbsolute() || !appBundle.toString().endsWith(".app") || !Files.isDirectory(appBundle)) {
      throw new IOException("Not an application: " + appBundle);
    }
    // macOS runs a downloaded application that was never moved from a read-only copy
    if (appBundle.toString().contains("/AppTranslocation/")) {
      throw new IOException("Move " + APP_NAME + " to the Applications folder before updating it");
    }
    if (!Files.isWritable(appBundle.getParent())) {
      throw new IOException("No permission to replace " + appBundle);
    }
  }

  private void extract(Path archive, Path target) throws IOException {
    // Unlike ZipInputStream, ditto keeps the permissions and symbolic links
    Process ditto = new ProcessBuilder("/usr/bin/ditto", "-x", "-k", archive.toAbsolutePath().toString(), target.toString())
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .start();
    try {
      if (ditto.waitFor() != 0) {
        throw new IOException("Could not unpack " + archive);
      }
    } catch (InterruptedException e) {
      ditto.destroy();
      Thread.currentThread().interrupt();
      throw new IOException("Interrupted while unpacking " + archive, e);
    }
  }

  private void checkComplete(Path bundle) throws IOException {
    if (!Files.isDirectory(bundle, LinkOption.NOFOLLOW_LINKS)) {
      throw new IOException("The update does not contain " + APP_NAME);
    }
    for (String file : REQUIRED_FILES) {
      if (!Files.isRegularFile(bundle.resolve(file))) {
        throw new IOException("The update is incomplete, missing " + file);
      }
    }
    try (DirectoryStream<Path> jars = Files.newDirectoryStream(bundle.resolve("Contents/Resources"), "lib")) {
      if (!jars.iterator().hasNext()) {
        throw new IOException("The update is incomplete, missing Contents/Resources/lib");
      }
    }
    for (String executable : List.of("Contents/MacOS/TAF", "Contents/Resources/java/bin/java")) {
      if (!Files.isExecutable(bundle.resolve(executable))) {
        throw new IOException("The update cannot be run: " + executable);
      }
    }
  }

  private void deleteRecursively(Path directory) {
    try {
      Files.walkFileTree(directory, new SimpleFileVisitor<>() {
        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
          Files.delete(file);
          return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path visited, IOException e) throws IOException {
          Files.delete(visited);
          return FileVisitResult.CONTINUE;
        }
      });
    } catch (IOException e) {
      log.warn("Could not delete {}", directory, e);
    }
  }
}
