package android.content;

import java.io.File;

/** Private JVM edge, never packaged; Gradle tests use File-only APIs instead. */
public class Context {
    private final File cacheDir;
    public Context() { this(null); }
    public Context(File cacheDir) { this.cacheDir = cacheDir; }
    public File getCacheDir() {
        return cacheDir == null ? new File(System.getProperty("profile.test.cache.dir", "build/profile-activity-cache/private-cache")) : cacheDir;
    }
    public Context getApplicationContext() { return this; }
}
