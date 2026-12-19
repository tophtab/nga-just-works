package gov.anzong.androidnga.util

import java.io.File
import java.util.function.BooleanSupplier

/**
 * One synchronous, worker-only operation for manual and automatic cache clearing. It never deletes
 * files itself: Glide and the profile store serialize deletion with their own writers. Unknown
 * cache-root siblings, application files, WebView data and external storage are not cleanup targets.
 */
object AppCacheCoordinator {
    enum class Result { CLEARED, BUSY, FAILED, UNSAFE, CANCELLED }

    interface Owners {
        fun prepareImages()
        fun clearProfiles()
        fun clearImages()
        fun clearAvatarUrls(): Boolean
    }

    @JvmStatic
    fun clear(
        cacheRoot: File?,
        filesDirectory: File?,
        owners: Owners?,
        canStart: BooleanSupplier?,
        canContinue: BooleanSupplier?,
    ): Result {
        if (owners == null || canStart == null || canContinue == null) return Result.FAILED
        return try {
            if (AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return Result.UNSAFE
            owners.prepareImages()
            // Initialization can touch disk and take time. Revalidate paths and the exact user's
            // selection/threshold before any deletion; manual callers have no size requirement.
            if (!canStart.asBoolean) return Result.CANCELLED
            if (AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return Result.UNSAFE
            owners.clearProfiles()
            if (!canContinue.asBoolean) return Result.CANCELLED
            if (AutoClearCachePolicy.safeAppCacheBytes(cacheRoot, filesDirectory) < 0L) return Result.UNSAFE
            owners.clearImages()
            if (!owners.clearAvatarUrls()) return Result.FAILED
            // Owner APIs can silently fail. A successful invocation alone must never produce the
            // manual success toast, including for zero-byte remnants or a no-op fake owner.
            if (AutoClearCachePolicy.areOwnedCachesCleared(cacheRoot, filesDirectory)) {
                Result.CLEARED
            } else {
                Result.FAILED
            }
        } catch (_: RuntimeException) {
            Result.FAILED
        }
    }
}
