package com.faforever.client.patch;

import com.faforever.client.fx.PlatformService;
import com.faforever.client.git.GitUpdateTask;
import com.faforever.client.i18n.I18n;
import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.preferences.AskAlwaysOrNever;
import com.faforever.client.preferences.Preferences;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import com.faforever.client.task.TaskService;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.attributes.FilterCommandRegistry;
import org.eclipse.jgit.lfs.BuiltinLFS;
import org.eclipse.jgit.lib.StoredConfig;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class GitLfsFeaturedModUpdaterTest {

  @Rule
  public TemporaryFolder folder = new TemporaryFolder();

  private final NotificationService notificationService = mock(NotificationService.class);
  private GitLfsFeaturedModUpdater instance;
  private FeaturedMod featuredMod;
  private Path exe;
  private byte[] releasedExe;
  private String branch;

  @Before
  public void setUp() throws Exception {
    Path mod = folder.newFolder("mod").toPath();
    exe = mod.resolve("TotalA.exe");
    releasedExe = new byte[100_000];
    new Random(1).nextBytes(releasedExe);

    BuiltinLFS.register();
    try (Git git = Git.init().setDirectory(mod.toFile()).call()) {
      BuiltinLFS.getInstance().getInstallCommand().setRepository(git.getRepository()).call();
      // A PC without git-lfs: the external command that JGit falls back on does not exist
      StoredConfig config = git.getRepository().getConfig();
      config.setString("filter", "lfs", "smudge", "no-such-git-lfs smudge -- %f");
      config.setString("filter", "lfs", "clean", "no-such-git-lfs clean -- %f");
      config.save();

      Files.writeString(mod.resolve(".gitattributes"), "TotalA.exe filter=lfs diff=lfs merge=lfs -text\n");
      Files.write(exe, releasedExe);
      git.add().addFilepattern(".").call();
      git.commit().setSign(false).setMessage("release").setAuthor("t", "t@t").setCommitter("t", "t@t").call();
      branch = git.getRepository().getBranch();
    }
    // A client that has just been started
    for (String command : List.copyOf(FilterCommandRegistry.getRegisteredFilterCommands())) {
      FilterCommandRegistry.unregister(command);
    }

    Preferences preferences = mock(Preferences.class);
    when(preferences.getFeaturedModRevertOption()).thenReturn(AskAlwaysOrNever.ALWAYS);
    PreferencesService preferencesService = mock(PreferencesService.class);
    when(preferencesService.getPreferences()).thenReturn(preferences);
    when(preferencesService.getCacheDirectory()).thenReturn(folder.newFolder("cache").toPath());
    when(preferencesService.getTotalAnnihilation("taesc"))
        .thenReturn(new TotalAnnihilationPrefs("taesc", exe, "", AskAlwaysOrNever.ALWAYS));

    TaskService taskService = mock(TaskService.class);
    when(taskService.submitTask(any(GitUpdateTask.class))).thenAnswer(invocation -> {
      GitUpdateTask task = invocation.getArgument(0);
      task.getFuture().complete(null);
      return task;
    });

    featuredMod = new FeaturedMod();
    featuredMod.setTechnicalName("taesc");
    featuredMod.setGitUrl("https://example.invalid/taesc.git");
    instance = new GitLfsFeaturedModUpdater(taskService, preferencesService, notificationService,
        mock(PlatformService.class), mock(I18n.class));
  }

  @Test
  public void restoresDamagedLfsFileOnFirstUpdateOfTheSession() throws Exception {
    Files.write(exe, new byte[]{'b', 'a', 'd'});

    instance.updateMod(featuredMod, branch).get(30, TimeUnit.SECONDS);

    assertArrayEquals(releasedExe, Files.readAllBytes(exe));
    verifyNoInteractions(notificationService);
  }
}
