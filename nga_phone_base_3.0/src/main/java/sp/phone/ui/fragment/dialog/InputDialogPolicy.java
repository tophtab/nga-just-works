package sp.phone.ui.fragment.dialog;

/** Shared input rules; Android UI, navigation and network operations remain in their owners. */
public final class InputDialogPolicy {
    private InputDialogPolicy() { }

    /** Preserve the existing UTF-16 length check rather than imposing a new encoding/trim rule. */
    public static boolean isCommentLengthValid(CharSequence value) {
        int length = value == null ? 0 : value.length();
        return length > 5 && length < 651;
    }

    /** Numeric text must obey the old picker bounds; incomplete drafts are never silently clamped. */
    public static Integer parseJump(CharSequence draft, int minimum, int maximum) {
        if (draft == null || minimum > maximum) return null;
        String value = draft.toString().trim();
        if (value.isEmpty()) return null;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') return null;
        }
        try {
            int parsed = Integer.parseInt(value);
            return parsed >= minimum && parsed <= maximum ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
