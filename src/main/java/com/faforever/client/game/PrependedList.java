package com.faforever.client.game;

import javafx.collections.ListChangeListener.Change;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.WeakListChangeListener;
import javafx.collections.transformation.TransformationList;

/**
 * A read-only view of one live list followed by another, the source. Like any {@link TransformationList} it only
 * listens weakly to both, so whoever creates it has to keep a reference to it.
 */
class PrependedList<E> extends TransformationList<E, E> {

  private final ObservableList<? extends E> head;
  /** Has to be kept here, because the head only refers to it weakly. */
  private final ListChangeListener<E> headListener = change -> forward(change, 0);

  PrependedList(ObservableList<? extends E> head, ObservableList<? extends E> source) {
    super(source);
    this.head = head;
    head.addListener(new WeakListChangeListener<>(headListener));
  }

  @Override
  protected void sourceChanged(Change<? extends E> change) {
    forward(change, head.size());
  }

  /** @param offset where the changed list begins in this one */
  private void forward(Change<? extends E> change, int offset) {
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
