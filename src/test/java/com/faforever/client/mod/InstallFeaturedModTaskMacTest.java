package com.faforever.client.mod;

import com.faforever.client.fx.PlatformService;
import com.faforever.client.i18n.I18n;
import com.faforever.client.io.DownloadService;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.test.AbstractPlainJavaFxTest;
import com.google.gson.Gson;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assume.assumeTrue;
import static org.mockito.Mockito.mock;

public class InstallFeaturedModTaskMacTest extends AbstractPlainJavaFxTest {

  @Rule
  public TemporaryFolder temporaryFolder = new TemporaryFolder();

  @Before
  public void onlyOnMac() {
    assumeTrue(com.sun.jna.Platform.isMac());
  }

  @Test
  public void installsModFromZip() throws Exception {
    installsModFromArchive("zip");
  }

  @Test
  public void installsModFrom7z() throws Exception {
    installsModFromArchive("7zip");
  }

  private void installsModFromArchive(String format) throws Exception {
    Path directory = temporaryFolder.getRoot().toPath();
    Path original = Files.createDirectories(directory.resolve("original"));
    for (String file : InstallFeaturedModTask.REQUIRED_BASE_FILES) {
      Files.writeString(original.resolve(file), "original");
    }
    Path mod = Files.createDirectories(directory.resolve("package/mod/données"));
    Files.writeString(mod.resolve("unité.txt"), "mod");
    Files.writeString(mod.resolveSibling("totala1.hpi"), "mod");
    Files.writeString(directory.resolve("package/readme.txt"), "not installed");
    Path archive = directory.resolve("mod." + format);
    assertEquals(0, new ProcessBuilder("/usr/bin/tar", "--format", format, "-cf", archive.toString(),
        "-C", directory.resolve("package").toString(), ".").inheritIO().start().waitFor());

    Path target = directory.resolve("target");
    InstallFeaturedModTask task = new InstallFeaturedModTask(mock(PlatformService.class), mock(PreferencesService.class),
        mock(NotificationService.class), mock(DownloadService.class), mock(I18n.class));
    task.setFeaturedMod(new FeaturedMod());
    task.setFeaturedModInstallSpecs(new Gson().fromJson(
        "{\"folders\": [{\"platforms\": [\"mac\"], \"regex\": \"^mod/(.*)\"}]}", FeaturedModInstallSpecs.class));
    task.setReferenceTaPath(original);
    task.setTargetPath(target);
    task.addInstallPackagePathOrUrl(archive.toString());
    task.call();

    assertEquals("mod", Files.readString(target.resolve("données/unité.txt")));
    assertEquals("mod", Files.readString(target.resolve("totala1.hpi")));
    assertEquals("original", Files.readString(target.resolve("totala2.hpi")));
    assertFalse(Files.exists(target.resolve("readme.txt")));
    // Unchanged files can be hard links: the player's own copy of the game must not change
    assertEquals("original", Files.readString(original.resolve("totala1.hpi")));
  }
}
