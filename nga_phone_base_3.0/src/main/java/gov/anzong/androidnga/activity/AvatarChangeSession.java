package gov.anzong.androidnga.activity;

/** One-shot state machine: picker, preview, upload, server confirmation, success or cancellation. */
final class AvatarChangeSession {
    private enum Stage { NEW, PICKING, PREVIEW, UPLOADING, POSTING, SUCCEEDED, CANCELLED }
    private Stage stage = Stage.NEW;
    synchronized boolean prepare() { if (stage != Stage.NEW) return false; stage = Stage.PICKING; return true; }
    synchronized boolean previewReady() { if (stage != Stage.PICKING) return false; stage = Stage.PREVIEW; return true; }
    synchronized boolean confirm() { if (stage != Stage.PREVIEW) return false; stage = Stage.UPLOADING; return true; }
    synchronized boolean uploadComplete() { if (stage != Stage.UPLOADING) return false; stage = Stage.POSTING; return true; }
    synchronized boolean succeed() { if (stage != Stage.POSTING) return false; stage = Stage.SUCCEEDED; return true; }
    synchronized boolean cancel() {
        if (stage == Stage.SUCCEEDED || stage == Stage.CANCELLED) return false;
        stage = Stage.CANCELLED; return true;
    }
    synchronized boolean isActive() { return stage != Stage.CANCELLED && stage != Stage.SUCCEEDED; }
    synchronized boolean isPicking() { return stage == Stage.PICKING; }
    synchronized boolean isPreview() { return stage == Stage.PREVIEW; }
    synchronized boolean isUploading() { return stage == Stage.UPLOADING; }
    synchronized boolean isPosting() { return stage == Stage.POSTING; }
}
