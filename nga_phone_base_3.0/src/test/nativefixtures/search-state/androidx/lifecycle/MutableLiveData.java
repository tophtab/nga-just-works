package androidx.lifecycle;
public class MutableLiveData<T> extends LiveData<T> {
    public MutableLiveData() {}
    public MutableLiveData(T initial) { super(initial); }
    public void setValue(T value) { current = value; }
    public void postValue(T value) { setValue(value); }
}
