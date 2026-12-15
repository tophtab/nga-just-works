package androidx.lifecycle;

import java.util.ArrayList;
import java.util.List;

/** Synchronous account notification boundary, not an Android lifecycle simulation. */
public class MutableLiveData<T> {
    private T value;
    private final List<Observer<? super T>> observers = new ArrayList<>();
    public MutableLiveData(T initial) { value = initial; }
    public T getValue() { return value; }
    public void setValue(T next) {
        value = next;
        for (Observer<? super T> observer : new ArrayList<>(observers)) observer.onChanged(next);
    }
    public void observeForever(Observer<? super T> observer) {
        observers.add(observer);
        observer.onChanged(value);
    }
    public void removeObserver(Observer<? super T> observer) { observers.remove(observer); }
}
