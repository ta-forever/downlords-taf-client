package com.faforever.client.game;

import javafx.beans.Observable;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import org.junit.Test;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;

public class PrependedListTest {

  private static StringProperty item(String value) {
    return new SimpleStringProperty(value);
  }

  private static String text(List<StringProperty> items) {
    return items.stream().map(StringProperty::get).collect(Collectors.joining());
  }

  /** A SortedList on top keeps its own copy from the change events alone, so it exposes a wrongly translated event. */
  @Test
  public void changesOfTheSourceReachListsOnTop() {
    ObservableList<StringProperty> source = FXCollections.observableArrayList(item -> new Observable[]{item});
    FilteredList<StringProperty> filtered = new FilteredList<>(source, item -> !item.get().equals("-"));
    PrependedList<StringProperty> list = new PrependedList<>(FXCollections.observableArrayList(item("1"), item("2")), filtered);
    SortedList<StringProperty> sorted = new SortedList<>(list, Comparator.comparing(StringProperty::get));

    source.addAll(item("c"), item("a"), item("b"));
    assertEquals("12cab", text(list));
    assertEquals("12abc", text(sorted));

    source.get(1).set("d");
    assertEquals("12cdb", text(list));
    assertEquals("12bcd", text(sorted));

    source.set(0, item("e"));
    source.remove(2);
    assertEquals("12ed", text(list));
    assertEquals("12de", text(sorted));

    FXCollections.sort(source, Comparator.comparing(StringProperty::get));
    assertEquals("12de", text(list));
    assertEquals("12de", text(sorted));

    filtered.setPredicate(item -> false);
    assertEquals("12", text(list));
    assertEquals("12", text(sorted));
  }

  @Test
  public void changesOfTheHeadReachListsOnTop() {
    ObservableList<StringProperty> head = FXCollections.observableArrayList(item("1"), item("2"), item("3"));
    ObservableList<StringProperty> source = FXCollections.observableArrayList(item("b"), item("a"));
    PrependedList<StringProperty> list = new PrependedList<>(head, source);
    SortedList<StringProperty> sorted = new SortedList<>(list, Comparator.comparing(StringProperty::get));

    head.remove(1);
    assertEquals("13ba", text(list));
    assertEquals("13ab", text(sorted));

    source.add(item("c"));
    assertEquals("13bac", text(list));
    assertEquals("13abc", text(sorted));

    head.clear();
    source.remove(0);
    assertEquals("ac", text(list));
    assertEquals("ac", text(sorted));
  }
}
