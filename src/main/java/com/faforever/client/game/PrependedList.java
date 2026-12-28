package com.faforever.client.game;

import javafx.collections.ListChangeListener.Change;
import javafx.collections.ObservableList;
import javafx.collections.transformation.TransformationList;

import java.util.List;

/**
 * A read-only view of some fixed items followed by a live source list. Like any {@link TransformationList} it only
 * listens weakly to its source, so whoever creates it has to keep a reference to it.
 */
class PrependedList<E> extends TransformationList<E, E> {

  private final List<E> head;

  PrependedList(List<? extends E> head, ObservableList<? extends E> source) {
    super(source);
    this.head = List.copyOf(head);
  }

  @Override
  protected void sourceChanged(Change<? extends E> change) {
    int offset = head.size();
    beginChange();
    while (change.next()) {
      int from = change.getFrom() + offset;
      int to = change.getTo() + offset;
      if (change.wasPermutated()) {
        int[] permutation = new int[to - from];
        for (int i = 0; i < permutation.length; i++) {
          permutation[i] = change.getPermutation(change.getFrom() + i) + offset;
        }
        nextPermutation(from, to, permutation);
      } else if (change.wasUpdated()) {
        for (int i = from; i < to; i++) {
          nextUpdate(i);
        }
      } else {
        nextReplace(from, to, change.getRemoved());
      }
    }
    endChange();
  }

  @Override
  public int getSourceIndex(int index) {
    return index < head.size() ? -1 : index - head.size();
  }

  @Override
  public int getViewIndex(int index) {
    return index + head.size();
  }

  @Override
  public E get(int index) {
    return index < head.size() ? head.get(index) : getSource().get(index - head.size());
  }

  @Override
  public int size() {
    return head.size() + getSource().size();
  }
}
