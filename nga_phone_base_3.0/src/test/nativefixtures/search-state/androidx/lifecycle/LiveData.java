package androidx.lifecycle;
public class LiveData<T> {
    protected T current;
    public LiveData() {}
    public LiveData(T initial) { current = initial; }
    public T getValue() { return current; }
}
