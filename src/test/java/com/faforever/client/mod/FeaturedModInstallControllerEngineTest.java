package com.faforever.client.mod;

import com.faforever.client.fa.oa.OaInstallationService;
import com.faforever.client.fa.oa.OaPlatform;
import com.faforever.client.fx.PlatformService;
import com.faforever.client.i18n.I18n;
import com.faforever.client.notification.NotificationService;
import com.faforever.client.preferences.AskAlwaysOrNever;
import com.faforever.client.preferences.PreferencesService;
import com.faforever.client.preferences.TotalAnnihilationPrefs;
import com.faforever.client.test.AbstractPlainJavaFxTest;
import com.faforever.client.theme.UiService;
import com.faforever.client.update.ClientConfiguration;
import com.faforever.client.update.ClientConfiguration.OaMod;
import com.faforever.client.update.ClientConfiguration.OaSupport;
import com.faforever.client.update.ClientConfiguration.OpenAnnihilation;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.scene.image.WritableImage;
import javafx.stage.Screen;
import org.junit.Test;
import org.testfx.util.WaitForAsyncUtils;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class FeaturedModInstallControllerEngineTest extends AbstractPlainJavaFxTest {

  private FeaturedModInstallController instance;

  private void load(boolean supported) throws Exception {
    load(supported, "{\"url\":\"http://x/y.zip\"}");
  }

  private void load(boolean supported, String installPackage) throws Exception {
    PreferencesService prefs = mock(PreferencesService.class);
    TotalAnnihilationPrefs taPrefs = new TotalAnnihilationPrefs("tacc", Path.of("games", "TAF-Core Contingency", "TotalA.exe"), "", AskAlwaysOrNever.NEVER);
    when(prefs.getTotalAnnihilation(anyString())).thenReturn(taPrefs);
    ClientConfiguration configuration = new ClientConfiguration();
    if (supported) {
      OaMod mod = new OaMod();
      mod.setModTechnical("tacc");
      mod.setSupport(OaSupport.OA_ONLY);
      OpenAnnihilation oa = new OpenAnnihilation();
      oa.setMods(List.of(mod));
      oa.setReleases(List.of());
      configuration.setOpenAnnihilation(oa);
    }
    when(prefs.getClientRemoteConfiguration()).thenReturn(configuration);
    UiService ui = mock(UiService.class);
    when(ui.createScene(any())).thenAnswer(i -> new Scene(i.getArgument(0)));
    I18n i18n = mock(I18n.class);
    when(i18n.get(anyString(), any())).thenAnswer(i -> i.getArgument(0));

    instance = new FeaturedModInstallController(prefs, ui, mock(ModService.class), mock(NotificationService.class), i18n,
        mock(PlatformService.class), new OaInstallationService(prefs));
    loadFxml("theme/featured_mod_install.fxml", clazz -> instance);
    FeaturedMod fm = new FeaturedMod();
    fm.setTechnicalName("tacc");
    fm.setDisplayName("Core Contingency");
    fm.setInstallPackage(installPackage);
    runOnFxThreadAndWait(() -> instance.setFeaturedMod(fm));
  }

  @Test
  public void engineSectionIsHiddenWhenTheServerDoesNotOfferOa() throws Exception {
    load(false);
    assertThat(instance.engineBox.isVisible(), is(false));
    assertThat(instance.engineBox.isManaged(), is(false));
  }

  @Test
  public void downloadLinksAreListedOnePerLineOnRequest() throws Exception {
    load(false, "{\"url\":\"https://x.org/mods/a-first-package.zip; https://x.org/mods/some/much/longer/path/to/show/how/it/wraps/Second%20Package%20v2.0.zip;\"}");
    assertThat(instance.downloadLinksButton.isVisible(), is(true));
    assertThat(instance.downloadLinksTextArea.isVisible(), is(false));
    double heightBefore = instance.getRoot().getScene().getWindow().getHeight();

    runOnFxThreadAndWait(() -> instance.downloadLinksButton.setSelected(true));
    assertThat(instance.downloadLinksTextArea.isVisible(), is(true));
    assertThat(instance.downloadLinksTextArea.getText(),
        is("https://x.org/mods/a-first-package.zip\nhttps://x.org/mods/some/much/longer/path/to/show/how/it/wraps/Second%20Package%20v2.0.zip"));
    // the links replace the options: a taller dialog would push the buttons off a small screen
    assertThat(instance.containerScrollPane.isVisible(), is(false));
    assertThat(instance.getRoot().getScene().getWindow().getHeight(), is(heightBefore));
    saveIfRequested();
  }

  @Test
  public void noDownloadLinksButtonWithoutAnInstallPackage() throws Exception {
    load(false, "{}");
    assertThat(instance.downloadLinksButton.isVisible(), is(false));
  }

  @Test
  public void theOptionsScrollOnASmallScreen() throws Exception {
    load(true, "{\"url\":\"https://x.org/a.zip; https://x.org/b.zip; https://x.org/c.zip; https://x.org/d.zip\"}");
    runOnFxThreadAndWait(() -> {
      instance.oaRadioButton.setSelected(true);
      instance.oaExistingRadioButton.setSelected(true);
    });
    WaitForAsyncUtils.waitForFxEvents();

    for (boolean links : new boolean[]{false, true}) {
      runOnFxThreadAndWait(() -> {
        instance.downloadLinksButton.setSelected(links);
        instance.fitStage(400);
        instance.getRoot().layout();
      });
      assertThat(instance.getRoot().getScene().getWindow().getHeight() <= 400, is(true));
      assertThat(instance.buttonBar.localToScene(instance.buttonBar.getBoundsInLocal()).getMaxY() <= 400, is(true));
    }
  }

  /** For looking at the result: set the environment variable URL_SNAPSHOT_DIR. */
  private void saveIfRequested() throws Exception {
    String directory = System.getenv("URL_SNAPSHOT_DIR");
    if (directory == null) {
      return;
    }
    WritableImage[] image = new WritableImage[1];
    runOnFxThreadAndWait(() -> {
      Scene scene = instance.getRoot().getScene();
      scene.getStylesheets().setAll(getThemeFileUrl("theme/colors.css").toExternalForm(),
          getThemeFileUrl("theme/style.css").toExternalForm());
      scene.getRoot().applyCss();
      scene.getWindow().sizeToScene();
      scene.getRoot().layout();
    });
    runOnFxThreadAndWait(() -> image[0] = instance.getRoot().getScene().snapshot(null));
    ImageIO.write(SwingFXUtils.fromFXImage(image[0], null), "png", new File(directory, "featured_mod_install.png"));
  }

  @Test
  public void engineSectionShowsAndSwitchingRevealsTheOaOptions() throws Exception {
    load(true);
    assertThat(instance.engineBox.isVisible(), is(true));
    // TotalA.exe cannot run on macOS
    boolean mac = com.sun.jna.Platform.isMac();
    assertThat(instance.cavedogRadioButton.isSelected(), is(!mac));
    assertThat(instance.cavedogRadioButton.isDisabled(), is(mac));
    assertThat(instance.oaOptionsBox.isVisible(), is(mac));

    runOnFxThreadAndWait(() -> instance.oaRadioButton.setSelected(true));
    assertThat(instance.oaOptionsBox.isVisible(), is(true));
    assertThat(instance.oaManagedRadioButton.isSelected(), is(true));
    assertThat(instance.oaExecutableTextField.isDisabled(), is(true));

    runOnFxThreadAndWait(() -> instance.oaExistingRadioButton.setSelected(true));
    assertThat(instance.oaExecutableTextField.isDisabled(), is(false));
    assertThat(instance.oaStatusLabel.getText(), is(""));
    assertThat(instance.oaUpdatesLabel.getText(), is("installFeaturedMod.oa.updates.own"));

    runOnFxThreadAndWait(() -> instance.oaSelfUpdatingRadioButton.setSelected(true));
    assertThat(instance.oaExecutableTextField.isDisabled(), is(true));
    assertThat(instance.oaUpdatesLabel.getText(), is("installFeaturedMod.oa.updates.oa"));
  }

  @Test
  public void aMacApplicationStandsForTheProgramInsideIt() throws Exception {
    Path app = Files.createTempDirectory("oa").resolve("Open Annihilation.app");
    Path exe = app.resolve("Contents").resolve("MacOS").resolve("open-annihilation");
    Files.createDirectories(exe.getParent());
    Files.createFile(exe);
    assertThat(OaPlatform.resolveExecutable(app), is(exe));
    assertThat(OaPlatform.resolveExecutable(exe), is(exe));
  }

  @Test
  public void theButtonsStayOnTheScreenWithTheOaOptionsShown() throws Exception {
    load(true);
    runOnFxThreadAndWait(() -> {
      instance.oaRadioButton.setSelected(true);
      instance.oaExistingRadioButton.setSelected(true);
    });
    WaitForAsyncUtils.waitForFxEvents();
    WaitForAsyncUtils.waitForFxEvents();
    double height = instance.getRoot().getScene().getWindow().getHeight();
    double screen = Screen.getPrimary().getVisualBounds().getHeight();
    System.out.println("dialog height " + height + ", screen " + screen + ", options " + instance.containerLayout.prefHeight(-1));
    assertThat(height <= screen, is(true));
  }
}
