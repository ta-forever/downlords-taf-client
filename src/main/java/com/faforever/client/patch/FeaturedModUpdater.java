package com.faforever.client.patch;

import com.faforever.client.mod.FeaturedMod;
import com.faforever.client.mod.FeaturedModVersion;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.StringProperty;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

public interface FeaturedModUpdater {

  /**
   * Updates the specified featured mod to the specified version. If {@code version} is null, it will update to the
   * latest version
   */
  CompletableFuture<String> updateMod(FeaturedMod featuredMod, @Nullable String version);

  /**
   * Like {@link #updateMod}, for an update the user has just asked for: it runs whatever the mod's auto-update
   * preference is and always checks the server. The user is still asked before local changes are overwritten.
   *
   * @return whether the update ran to completion; {@code false} if the user declined or it failed (already reported)
   */
  CompletableFuture<Boolean> forceUpdateMod(FeaturedMod featuredMod, @Nullable String version);

  /**
   * Returns {@code true} if this updater is able to update the specified featured mod.
   */
  boolean canUpdate(FeaturedMod featuredMod);
}
