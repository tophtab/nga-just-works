package sp.phone.view.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** A view-local scan cache; uncertain edits always use the unchanged full parser. */
final class InlineMediaScan {
    private List<InlineMediaSource.Token> tokens = Collections.emptyList();
    private String attachmentsPrefix;
    private CharSequence sourceOwner;
    private int sourceLength = -1;
    private boolean fullRequired = true;
    private final List<Boundary> boundaries = new ArrayList<>();
    private Edit pending;

    void beforeChange(CharSequence source, int start, int removed, int added) {
        if (fullRequired || pending != null || source != sourceOwner || source.length() != sourceLength
                || start < 0 || start > sourceLength || removed < 0 || added < 0
                || removed + added != 1 || start + removed > sourceLength
                || (removed == 1 && structural(source.charAt(start))) || !plainAt(start)) {
            invalidate();
            return;
        }
        pending = new Edit(start, removed, added);
    }

    void changed(CharSequence source, int start, int removed, int added) {
        if (pending == null || pending.confirmed || source != sourceOwner
                || start != pending.start || removed != pending.removed
                || added != pending.added || source.length() != sourceLength + added - removed
                || (added == 1 && structural(source.charAt(start)))) {
            invalidate();
            return;
        }
        pending.confirmed = true;
    }

    List<InlineMediaSource.Token> scan(CharSequence source, String prefix) {
        int expectedLength = sourceLength + (pending == null ? 0 : pending.added - pending.removed);
        if (fullRequired || source != sourceOwner || !Objects.equals(attachmentsPrefix, prefix)
                || source.length() != expectedLength || (pending != null && !pending.confirmed)) {
            String snapshot = source.toString();
            tokens = InlineMediaSource.parse(snapshot, prefix);
            boundaries.clear();
            for (int i = 0; i < snapshot.length(); i++) {
                char c = snapshot.charAt(i);
                if (c == '[' || c == ']') {
                    // Unlike emoticons, image contents start after the opening ']'.
                    // Reject even unknown/invalid or multiline images, not just parsed tokens.
                    boolean plainAfter = c == ']' && !snapshot.regionMatches(true, i - 4, "[img]", 0, 5);
                    boundaries.add(new Boundary(i, plainAfter));
                }
            }
            attachmentsPrefix = prefix;
            sourceOwner = source;
            fullRequired = false;
        } else if (pending != null) {
            int delta = pending.added - pending.removed;
            List<InlineMediaSource.Token> shifted = new ArrayList<>(tokens.size());
            for (InlineMediaSource.Token token : tokens) {
                shifted.add(token.start < pending.start ? token : new InlineMediaSource.Token(
                        token.start + delta, token.end + delta, token.source, token.resource, token.image));
            }
            tokens = shifted;
            for (Boundary boundary : boundaries) {
                if (boundary.offset >= pending.start) boundary.offset += delta;
            }
        }
        sourceLength = source.length();
        pending = null;
        return tokens;
    }

    void invalidate() {
        fullRequired = true;
        sourceOwner = null;
        tokens = Collections.emptyList();
        boundaries.clear();
        pending = null;
    }

    private static boolean structural(char c) {
        return c == '[' || c == ']' || c == '\n' || c == '\r';
    }

    /** A match cannot cross '[' or ']', except the ']' in its exact image opener. */
    private boolean plainAt(int position) {
        int low = 0;
        int high = boundaries.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (boundaries.get(middle).offset < position) low = middle + 1;
            else high = middle;
        }
        return low == 0 || boundaries.get(low - 1).plainAfter;
    }

    private static final class Boundary {
        int offset;
        final boolean plainAfter;

        Boundary(int offset, boolean plainAfter) {
            this.offset = offset;
            this.plainAfter = plainAfter;
        }
    }

    private static final class Edit {
        final int start;
        final int removed;
        final int added;
        boolean confirmed;

        Edit(int start, int removed, int added) {
            this.start = start;
            this.removed = removed;
            this.added = added;
        }
    }
}
