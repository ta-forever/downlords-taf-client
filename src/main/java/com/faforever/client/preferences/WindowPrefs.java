package com.faforever.client.preferences;

import com.faforever.client.main.event.NavigationItem;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.nio.file.Path;

public class WindowPrefs {

  private final IntegerProperty width;
  private final IntegerProperty height;
  private final BooleanProperty maximized;
  private final BooleanProperty openFullScreen;
  private final DoubleProperty x;
  private final DoubleProperty y;
  private final ObjectProperty<Path> backgroundImagePath;

  public WindowPrefs() {
    // The macOS title bar takes some of the height: 600 would cut the bottom of the login screen.
    // Below 1400, the main menu overlaps itself in some languages.
    boolean isMac = com.sun.jna.Platform.isMac();
    this.width = new SimpleIntegerProperty(isMac ? 1400 : 800);
    this.height = new SimpleIntegerProperty(isMac ? 820 : 600);
    x = new SimpleDoubleProperty(-1d);
    y = new SimpleDoubleProperty(-1d);
    maximized = new SimpleBooleanProperty();
    openFullScreen = new SimpleBooleanProperty();
    backgroundImagePath = new SimpleObjectProperty<>();
  }

  public int getWidth() {
    return width.get();
  }

  public void setWidth(int width) {
    this.width.set(width);
  }

  public IntegerProperty widthProperty() {
    return width;
  }

  public int getHeight() {
    return height.get();
  }

  public void setHeight(int height) {
    this.height.set(height);
  }

  public IntegerProperty heightProperty() {
    return height;
  }

  public boolean getMaximized() {
    return maximized.get();
  }

  public void setMaximized(boolean maximized) {
    this.maximized.set(maximized);
  }

  public BooleanProperty maximizedProperty() {
    return maximized;
  }

  public boolean getOpenFullScreen() {
    return openFullScreen.get();
  }

  public void setOpenFullScreen(boolean openFullScreen) {
    this.openFullScreen.set(openFullScreen);
  }

  public BooleanProperty openFullScreenProperty() {
    return openFullScreen;
  }

  public double getX() {
    return x.get();
  }

  public void setX(double x) {
    this.x.set(x);
  }

  public DoubleProperty xProperty() {
    return x;
  }

  public double getY() {
    return y.get();
  }

  public void setY(double y) {
    this.y.set(y);
  }

  public DoubleProperty yProperty() {
    return y;
  }

  public ObjectProperty<Path> backgroundImagePathProperty() {
    return backgroundImagePath;
  }

  public Path getBackgroundImagePath() {
    return backgroundImagePath.getValue();
  }

  public void setBackgroundImagePath(Path path) {
    this.backgroundImagePath.setValue(path);
  }
}
