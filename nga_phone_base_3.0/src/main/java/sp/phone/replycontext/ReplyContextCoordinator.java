package sp.phone.replycontext;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import sp.phone.replycontext.ReplyHeaderReference.Target;

/** One response's main-thread recovery owner. No parent traversal, account retry or page fan-out. */
public final class ReplyContextCoordinator {
    public static final int MAX_NETWORK_PARENTS = 3;
    public static final int MAX_TARGETS = 128;
    public interface Result<T> { void complete(T value); }
    public interface Source {
        Original original(Target target);
        void cached(Set<Target> targets, Result<Map<Target, ReplyContextBody>> callback);
        void load(Target target, Result<ReplyContextBody> callback);
    }
    public static final class Original {
        public final boolean present;
        public final ReplyContextBody body;
        public Original(boolean present, ReplyContextBody body) { this.present = present; this.body = body; }
    }

    private final Set<Target> targets;
    private final Source source;
    private final BooleanSupplier current;
    private final BooleanSupplier foreground;
    private final Consumer<Target> changed;
    private final Map<Target, ReplyContextBody> bodies = new HashMap<>();
    private final Set<Target> originalChecked = new HashSet<>();
    private final Set<Target> resolved = new HashSet<>();
    private final Set<Target> attempted = new HashSet<>();
    private final LinkedHashSet<Target> waiting = new LinkedHashSet<>();
    private boolean cacheStarted;
    private boolean cacheFinished;
    private boolean closed;
    private Target inFlight;

    public ReplyContextCoordinator(Set<Target> targets, Source source, BooleanSupplier current,
                                   BooleanSupplier foreground, Consumer<Target> changed) {
        LinkedHashSet<Target> bounded = new LinkedHashSet<>();
        for (Target target : targets) {
            if (bounded.size() >= MAX_TARGETS) break;
            if (target != null) bounded.add(target);
        }
        this.targets = Collections.unmodifiableSet(bounded);
        this.source = source; this.current = current; this.foreground = foreground; this.changed = changed;
    }

    /** Called only for an actually bound child; original-page hits require no callback/notification. */
    public ReplyContextBody getOrRequest(Target target) {
        if (!valid() || target == null || !targets.contains(target)) return null;
        if (resolved.contains(target)) return bodies.get(target);
        if (originalChecked.add(target)) {
            Original original = source.original(target);
            if (original != null && original.present) {
                remember(target, original.body);
                return bodies.get(target); // Known empty/blocked/ambiguous source is not bypassed.
            }
        }
        if (!foreground.getAsBoolean()) return null;
        waiting.add(target);
        if (!cacheStarted) {
            cacheStarted = true;
            try { source.cached(targets, this::cacheComplete); }
            catch (RuntimeException ignored) { cacheComplete(Collections.emptyMap()); }
        }
        pump();
        return bodies.get(target);
    }

    private void cacheComplete(Map<Target, ReplyContextBody> cached) {
        if (!valid() || cacheFinished) return;
        cacheFinished = true;
        if (cached != null) for (Map.Entry<Target, ReplyContextBody> entry : cached.entrySet()) {
            Target target = entry.getKey();
            if (!targets.contains(target) || resolved.contains(target)) continue;
            ReplyContextBody body = entry.getValue();
            if (body != null && !target.equals(body.target)) continue;
            remember(target, body);
            notifyReady(target);
        }
        pump();
    }

    private void pump() {
        if (!valid() || !foreground.getAsBoolean() || !cacheFinished || inFlight != null
                || attempted.size() >= MAX_NETWORK_PARENTS) return;
        Iterator<Target> iterator = waiting.iterator();
        Target next = null;
        while (iterator.hasNext()) {
            Target candidate = iterator.next(); iterator.remove();
            if (!resolved.contains(candidate) && !attempted.contains(candidate)) { next = candidate; break; }
        }
        if (next == null) return;
        final Target requested = next;
        attempted.add(requested);
        inFlight = requested;
        Result<ReplyContextBody> callback = body -> {
            if (!valid() || inFlight != requested) return;
            inFlight = null;
            remember(requested, body);
            notifyReady(requested);
            pump();
        };
        try { source.load(requested, callback); }
        catch (RuntimeException ignored) { callback.complete(null); }
    }

    private void remember(Target target, ReplyContextBody body) {
        resolved.add(target);
        if (body != null && target.equals(body.target)) bodies.put(target, body);
    }
    private boolean valid() { return !closed && current.getAsBoolean(); }
    private void notifyReady(Target target) {
        if (valid() && foreground.getAsBoolean() && bodies.containsKey(target)) changed.accept(target);
    }

    /** Resume keeps the same attempts/cache; it never resets a page's network budget. */
    public void resume() {
        if (!valid() || !foreground.getAsBoolean()) return;
        for (Target target : bodies.keySet()) notifyReady(target);
        pump();
    }
    public void close() {
        closed = true; waiting.clear(); bodies.clear(); resolved.clear(); inFlight = null;
    }
}
