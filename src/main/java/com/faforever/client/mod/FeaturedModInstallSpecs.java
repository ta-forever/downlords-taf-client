package com.faforever.client.mod;

import lombok.Value;

import java.util.Arrays;
import java.util.List;

@Value
public class FeaturedModInstallSpecs {
  /** One or more URLs, separated by semicolons. */
  String url;
  List<FeaturedModInstallFolders> folders;

  /** The URLs one by one; empty if the mod has no install package. */
  public List<String> getUrls() {
    return url == null ? List.of()
        : Arrays.stream(url.split(";")).map(String::trim).filter(part -> !part.isEmpty()).toList();
  }
}
