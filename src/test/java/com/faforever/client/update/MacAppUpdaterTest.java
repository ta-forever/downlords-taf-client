package com.faforever.client.update;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;
import static org.junit.Assume.assumeTrue;
import static org.junit.Assert.assertThrows;

/**
 * Runs the real update script on throwaway applications. Nothing is opened: TAF_OPEN is replaced by a command that
 * stands for the new version starting, or not.
 */
public class MacAppUpdaterTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private Path installDirectory;
  private Path appBundle;

  @Before
  public void setUp() throws Exception {
    assumeTrue(com.sun.jna.Platform.isMac());
    installDirectory = folder.newFolder("Applications with space").toPath().toRealPath();
    appBundle = createApp(installDirectory, "old");
  }

  @Test
  public void installsAndKeepsThePreviousVersion() throws Exception {
    // A version that starts removes the marker
    update(archiveOf("new"), "/bin/rm -f '" + installDirectory + "/.taf-update-pending'", 0);

    assertThat(versionOf(appBundle), is("new"));
    assertThat(versionOf(installDirectory.resolve("TAF.app.previous")), is("old"));
    assertThat(stagingDirectories(), is(0L));
  }

  @Test
  public void putsThePreviousVersionBackWhenTheNewOneDoesNotStart() throws Exception {
    update(archiveOf("new"), "/usr/bin/true", 1);

    assertThat(versionOf(appBundle), is("old"));
    assertThat(Files.exists(installDirectory.resolve("TAF.app.previous")), is(false));
    assertThat(Files.exists(installDirectory.resolve(".taf-update-pending")), is(false));
  }

  @Test
  public void keepsANewVersionThatIsStillStarting() throws Exception {
    // Looks like the java process of the launcher, and does not remove the marker in time
    Path pid = folder.newFile().toPath();
    update(archiveOf("new"), "/usr/bin/perl -e 'sleep 60' -- -Dtaf.appBundle=\"" + appBundle
        + "\" -DnativeDir=native </dev/null >/dev/null 2>&1 & echo $! > '" + pid + "'", 0);
    ProcessHandle.of(Long.parseLong(Files.readString(pid).trim())).ifPresent(ProcessHandle::destroy);

    assertThat(versionOf(appBundle), is("new"));
    assertThat(versionOf(installDirectory.resolve("TAF.app.previous")), is("old"));
  }

  @Test
  public void changesNothingWhenTheClientDoesNotQuit() throws Exception {
    Process client = new ProcessBuilder("/bin/sleep", "60").start();
    try {
      Process script = updater("/usr/bin/true", "1").start(archiveOf("new"), appBundle, client.pid());
      assertThat(script.waitFor(60, TimeUnit.SECONDS), is(true));
      assertThat(script.exitValue(), is(1));
    } finally {
      client.destroy();
    }
    assertThat(versionOf(appBundle), is("old"));
    assertThat(stagingDirectories(), is(0L));
  }

  @Test
  public void refusesAnIncompleteUpdate() throws Exception {
    Path source = folder.newFolder().toPath();
    Path app = createApp(source, "new");
    Files.delete(app.resolve("Contents/Resources/native/faf-uid"));

    IOException e = assertThrows(IOException.class,
        () -> new MacAppUpdater().start(zip(source), appBundle, 1));

    assertThat(e.getMessage(), containsString("faf-uid"));
    assertThat(versionOf(appBundle), is("old"));
    assertThat(stagingDirectories(), is(0L));
  }

  @Test
  public void refusesADamagedArchive() throws Exception {
    Path archive = folder.newFile().toPath();
    Files.writeString(archive, "not an archive");

    assertThrows(IOException.class, () -> new MacAppUpdater().start(archive, appBundle, 1));

    assertThat(versionOf(appBundle), is("old"));
    assertThat(stagingDirectories(), is(0L));
  }

  private void update(Path archive, String open, int expectedExitCode) throws Exception {
    Process client = new ProcessBuilder("/usr/bin/true").start();
    client.waitFor();
    Process script = updater(open, "5").start(archive, appBundle, client.pid());
    assertThat(script.waitFor(90, TimeUnit.SECONDS), is(true));
    assertThat(script.exitValue(), is(expectedExitCode));
  }

  private MacAppUpdater updater(String open, String quitTimeout) throws IOException {
    Path openScript = folder.newFile().toPath();
    Files.writeString(openScript, "#!/bin/sh\n" + open + "\n");
    assertThat(openScript.toFile().setExecutable(true), is(true));
    return new MacAppUpdater() {
      @Override
      List<String> command(Path script, long pidToWaitFor, Path bundle, Path newBundle) {
        List<String> command = new ArrayList<>(List.of("/usr/bin/env", "TAF_OPEN=" + openScript,
            "TAF_QUIT_TIMEOUT=" + quitTimeout, "TAF_START_TIMEOUT=5"));
        command.addAll(super.command(script, pidToWaitFor, bundle, newBundle));
        return command;
      }
    };
  }

  private Path createApp(Path directory, String version) throws IOException {
    Path app = directory.resolve("TAF.app");
    for (String file : List.of("Contents/Info.plist", "Contents/MacOS/TAF", "Contents/Resources/java/bin/java",
        "Contents/Resources/native/faf-ice-adapter.jar", "Contents/Resources/native/faf-uid",
        "Contents/Resources/native/bin/gpgnet4ta", "Contents/Resources/native/bin/maptool",
        "Contents/Resources/lib/client.jar")) {
      Path path = app.resolve(file);
      Files.createDirectories(path.getParent());
      Files.writeString(path, version);
      assertThat(path.toFile().setExecutable(true), is(true));
    }
    return app;
  }

  private Path archiveOf(String version) throws Exception {
    Path source = folder.newFolder().toPath();
    createApp(source, version);
    return zip(source);
  }

  private Path zip(Path source) throws Exception {
    Path archive = folder.newFile().toPath();
    // As tools/macos/package.sh does
    Process ditto = new ProcessBuilder("/usr/bin/ditto", "-c", "-k", "--norsrc", "--keepParent",
        source.resolve("TAF.app").toString(), archive.toString())
        .inheritIO().start();
    assertThat(ditto.waitFor(), is(0));
    return archive;
  }

  private String versionOf(Path app) throws IOException {
    return Files.readString(app.resolve("Contents/Info.plist"));
  }

  private long stagingDirectories() throws IOException {
    try (Stream<Path> files = Files.list(installDirectory)) {
      return files.filter(Files::isDirectory)
          .filter(path -> path.getFileName().toString().startsWith(".taf-update-"))
          .count();
    }
  }
}
