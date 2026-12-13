package androidx.lifecycle;
public class MutableLiveData<T> {
    private T value;
    public MutableLiveData(T initial) { value = initial; }
    public T getValue() { return value; }
    public void setValue(T next) { value = next; }
    public void postValue(T next) { fixture.Environment.postedValues++; fixture.Environment.queue.add(() -> value = next); }
}
