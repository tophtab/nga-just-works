package gov.anzong.androidnga.activity

/** One-shot state machine: picker, preview, upload, server confirmation, success or cancellation. */
class AvatarChangeSession {
    private enum class Stage {
        NEW,
        PICKING,
        PREVIEW,
        UPLOADING,
        POSTING,
        SUCCEEDED,
        CANCELLED,
    }

    private var stage = Stage.NEW

    @Synchronized
    fun prepare(): Boolean {
        if (stage != Stage.NEW) return false
        stage = Stage.PICKING
        return true
    }

    @Synchronized
    fun previewReady(): Boolean {
        if (stage != Stage.PICKING) return false
        stage = Stage.PREVIEW
        return true
    }

    @Synchronized
    fun confirm(): Boolean {
        if (stage != Stage.PREVIEW) return false
        stage = Stage.UPLOADING
        return true
    }

    @Synchronized
    fun uploadComplete(): Boolean {
        if (stage != Stage.UPLOADING) return false
        stage = Stage.POSTING
        return true
    }

    @Synchronized
    fun succeed(): Boolean {
        if (stage != Stage.POSTING) return false
        stage = Stage.SUCCEEDED
        return true
    }

    @Synchronized
    fun cancel(): Boolean {
        if (stage == Stage.SUCCEEDED || stage == Stage.CANCELLED) return false
        stage = Stage.CANCELLED
        return true
    }

    @Synchronized
    fun isActive(): Boolean = stage != Stage.CANCELLED && stage != Stage.SUCCEEDED

    @Synchronized
    fun isPicking(): Boolean = stage == Stage.PICKING

    @Synchronized
    fun isPreview(): Boolean = stage == Stage.PREVIEW

    @Synchronized
    fun isUploading(): Boolean = stage == Stage.UPLOADING

    @Synchronized
    fun isPosting(): Boolean = stage == Stage.POSTING
}
