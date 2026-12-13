package fixture;

import android.content.Context;
import sp.phone.ui.adapter.BaseAppendableAdapter;
import androidx.recyclerview.widget.RecyclerView;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The key contract is exactly Objects.equals, not a naked hash or a subset of old equals. */
public final class CompatibilityFixture {
    public static void equalsContract() {
        GenericProbe generic = new GenericProbe();
        Item first = new Item(1, 0, "Aa");
        Item hashCollision = new Item(1, 0, "BB"); // String.hashCode collision with Aa.
        require(first.hashCode() == hashCollision.hashCode(), "fixture must exercise a real hash collision");
        require(!first.equals(hashCollision), "unequal colliding identities must remain distinct");
        generic.setData(new ArrayList<>(List.of(first)));
        generic.appendData(List.of(hashCollision, new Item(1, 0, "Aa")));
        equal(2, generic.getItemCount(), "generic null-key path preserves equals semantics");
        require(generic.getItem(1) == hashCollision, "hash collision must not discard distinct entity");

        KeyedProbe topic = new KeyedProbe();
        Item plain = new Item(12, 0, null);
        Item reply = new Item(12, 19, null);
        Item cached = new Item(12, 0, "owner-42");
        topic.setData(new ArrayList<>(List.of(plain)));
        topic.appendData(List.of(reply, cached, new Item(12, 0, null)));
        equal(3, topic.getItemCount(), "topic identity includes pid and cache equality fields");
    }

    private static final class Item {
        final int tid, pid; final String cache;
        Item(int tid, int pid, String cache) { this.tid=tid; this.pid=pid; this.cache=cache; }
        @Override public boolean equals(Object value) {
            if (!(value instanceof Item)) return false;
            Item other=(Item)value;
            return tid==other.tid && pid==other.pid && Objects.equals(cache, other.cache);
        }
        @Override public int hashCode() { return Objects.hash(tid,pid,cache); }
    }

    private abstract static class Probe extends BaseAppendableAdapter<Item, RecyclerView.ViewHolder> {
        Probe() { super(new Context()); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) { return new RecyclerView.ViewHolder(new View()); }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {}
    }
    private static final class GenericProbe extends Probe {}
    private static final class KeyedProbe extends Probe {
        @Override protected Object getItemKey(Item item) { return item == null ? null : new Key(item.tid, item.pid, item.cache); }
    }
    private static final class Key {
        final int tid,pid; final String cache;
        Key(int tid,int pid,String cache) { this.tid=tid;this.pid=pid;this.cache=cache; }
        @Override public boolean equals(Object o) {
            return o instanceof Key && tid==((Key)o).tid && pid==((Key)o).pid && Objects.equals(cache,((Key)o).cache);
        }
        @Override public int hashCode() { return Objects.hash(tid,pid,cache); }
    }
    private static void equal(Object a,Object b,String why) { require(Objects.equals(a,b),why+": expected="+a+" actual="+b); }
    private static void require(boolean ok,String why) { if(!ok) throw new AssertionError(why); }
}
