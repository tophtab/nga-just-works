package gov.anzong.androidnga.launcher;

/** Pure alias-only policy; the Android adapter never exposes a setter for the real MainActivity. */
final class LauncherIconPolicy {
    enum Alias { CLASSIC, MIUIX }
    enum Status { ALREADY_SYNCED, APPLIED, CLASSIC_FALLBACK, FAILED }

    interface Components {
        boolean isMainEnabled();
        boolean isEnabled(Alias alias);
        boolean resolvesToMain(Alias alias);
        void setEnabled(Alias alias, boolean enabled);
        void setAtomically(Alias selected);
    }

    static final class Result {
        final Status status;
        final RuntimeException failure;

        Result(Status status, RuntimeException failure) {
            this.status = status;
            this.failure = failure;
        }
    }

    /** Keep the persisted appearance as the only input; never predict a preference write. */
    static Result sync(boolean miuixStyle, boolean atomic, Components components) {
        Alias selected = miuixStyle ? Alias.MIUIX : Alias.CLASSIC;
        try {
            requireMain(components);
            if (isSelected(components, selected)) {
                return new Result(Status.ALREADY_SYNCED, null);
            }
            select(components, selected, atomic);
            requireSelected(components, selected);
            return new Result(Status.APPLIED, null);
        } catch (RuntimeException failure) {
            try {
                restoreClassic(components, atomic);
                requireSelected(components, Alias.CLASSIC);
                return new Result(Status.CLASSIC_FALLBACK, failure);
            } catch (RuntimeException recoveryFailure) {
                failure.addSuppressed(recoveryFailure);
                return new Result(Status.FAILED, failure);
            }
        }
    }

    private static void restoreClassic(Components components, boolean atomic) {
        requireMain(components);
        if (isSelected(components, Alias.CLASSIC)) {
            return;
        }
        if (atomic) {
            try {
                select(components, Alias.CLASSIC, true);
                requireSelected(components, Alias.CLASSIC);
                return;
            } catch (RuntimeException ignored) {
                // An OEM can reject the batch API. Recovery may use enable-before-disable;
                // it must never remove the last working launcher just to restore exclusivity.
            }
        }
        select(components, Alias.CLASSIC, false);
    }

    private static void select(Components components, Alias selected, boolean atomic) {
        requireMain(components);
        if (atomic) {
            components.setAtomically(selected);
        } else {
            components.setEnabled(selected, true);
            // Verify the replacement's real MAIN/LAUNCHER resolution BEFORE retiring the old one.
            if (!components.isEnabled(selected) || !components.resolvesToMain(selected)) {
                throw new IllegalStateException("Replacement launcher does not resolve to Main: " + selected);
            }
            requireMain(components);
            components.setEnabled(other(selected), false);
        }
    }

    private static boolean isSelected(Components components, Alias selected) {
        return components.isEnabled(selected) && !components.isEnabled(other(selected))
                && components.resolvesToMain(selected);
    }

    private static void requireSelected(Components components, Alias selected) {
        requireMain(components);
        if (!isSelected(components, selected)) {
            throw new IllegalStateException("Launcher readback did not select " + selected);
        }
    }

    private static void requireMain(Components components) {
        if (!components.isMainEnabled()) {
            throw new IllegalStateException("Real MainActivity must remain enabled");
        }
    }

    private static Alias other(Alias alias) {
        return alias == Alias.CLASSIC ? Alias.MIUIX : Alias.CLASSIC;
    }

    private LauncherIconPolicy() { }
}
