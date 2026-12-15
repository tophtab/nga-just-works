package gov.anzong.androidnga.util;

import java.io.File;
import java.util.function.BooleanSupplier;

/**
 * One synchronous, worker-only operation for manual and automatic cache clearing. It never deletes
 * files itself: Glide and the profile store serialize deletion with their own writers. Unknown
 * cache-root siblings, application files, WebView data and external storage are not cleanup targets.
 */
public final class AppCacheCoordinator {
    public enum Result { CLEARED, BUSY, FAILED, UNSAFE, CANCELLED }

    public interface Owners {
        void prepareImages();
        void clearProfiles();
        void clearImages();
        boolean clearAvatarUrls();
    }

    private AppCacheCoordinator() { }

    public static Result clear(File cacheRoot, File filesDirectory, Owners owners,
                               BooleanSupplier canStart, BooleanSupplier canContinue) {
        if (owners == null || canStart == null || canContinue == null) return Result.FAILED;
        try {
            if (AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return Result.UNSAFE;
            owners.prepareImages();
            // Initialization can touch disk and take time. Revalidate paths and the exact user's
            // selection/threshold before any deletion; manual callers have no size requirement.
            if (!canStart.getAsBoolean()) return Result.CANCELLED;
            if (AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return Result.UNSAFE;
            owners.clearProfiles();
            if (!canContinue.getAsBoolean()) return Result.CANCELLED;
            if (AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return Result.UNSAFE;
            owners.clearImages();
            if (!owners.clearAvatarUrls()) return Result.FAILED;
            // Owner APIs can silently fail. A successful invocation alone must never produce the
            // manual success toast, including for zero-byte remnants or a no-op fake owner.
            return AutoClearCachePolicy.areOwnedCachesCleared(cacheRoot, filesDirectory)
                    ? Result.CLEARED : Result.FAILED;
        } catch (RuntimeException ignored) {
            return Result.FAILED;
        }
    }
}
