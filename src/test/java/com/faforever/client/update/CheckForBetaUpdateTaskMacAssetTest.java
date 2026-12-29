package com.faforever.client.update;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

public class CheckForBetaUpdateTaskMacAssetTest {

  @Test
  public void picksTheMacPackageAmongTheOthers() {
    List<GitHubAssets> assets = assets("tafclient_unix_2026_12_30.tar.gz", "tafclient_windows-x32_2026_12_30.zip",
        "tafclient_macos_arm64_2026.12.30.zip.sig", "tafclient_macos_arm64_2026.12.30.zip");

    assertThat(CheckForBetaUpdateTask.findMacAsset(assets).map(GitHubAssets::getName).orElse(null),
        is("tafclient_macos_arm64_2026.12.30.zip"));
  }

  @Test
  public void offersNothingWhenTheReleaseHasNoMacPackage() {
    List<GitHubAssets> assets = assets("tafclient_unix_2026_12_30.tar.gz", "tafclient_windows-x32_2026_12_30.zip");

    assertThat(CheckForBetaUpdateTask.findMacAsset(assets).isPresent(), is(false));
  }

  private static List<GitHubAssets> assets(String... names) {
    return Arrays.stream(names).map(name -> {
      GitHubAssets asset = new GitHubAssets();
      asset.setName(name);
      return asset;
    }).collect(Collectors.toList());
  }
}
