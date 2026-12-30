package gov.anzong.androidnga.util

import gov.anzong.androidnga.common.base.JavaBean
import org.junit.AfterClass
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class AutoClearCacheTest {

    @get:Rule
    val tempDir = TemporaryFolder()

    private val mib = 1024L * 1024L
    private val keyA = "a".repeat(64)
    private val keyB = "b".repeat(64)

    @Test
    fun policy_thresholdsCooldownRunGateAndSafeBoundary() {
        for (setting in listOf("50", "100", "200")) {
            val limit = setting.toLong() * mib
            assertEquals(limit, AutoClearCachePolicy.thresholdBytes(setting))
            assertFalse(AutoClearCachePolicy.shouldClear(setting, limit - 1))
            assertTrue(AutoClearCachePolicy.shouldClear(setting, limit))
        }
        for (bad in listOf(null, "", "0", "050", " 200", "-200", "500", "false")) {
            assertEquals(0L, AutoClearCachePolicy.thresholdBytes(bad))
            assertFalse(AutoClearCachePolicy.shouldClear(bad, Long.MAX_VALUE))
        }
        val cd = AutoClearCachePolicy.COOLDOWN_MILLIS
        assertTrue(AutoClearCachePolicy.isAttemptDue(10_000L, 0L))
        assertFalse(AutoClearCachePolicy.isAttemptDue(10_000L + cd - 1, 10_000L))
        assertTrue(AutoClearCachePolicy.isAttemptDue(10_000L + cd, 10_000L))
        assertFalse(AutoClearCachePolicy.isAttemptDue(9_999L, 10_000L))
        assertFalse(AutoClearCachePolicy.isAttemptDue(-1L, 0L))

        val gate = AutoClearCachePolicy.RunGate()
        val ready = CountDownLatch(8); val start = CountDownLatch(1); val done = CountDownLatch(8)
        val winners = AtomicInteger()
        repeat(8) {
            Thread { ready.countDown(); try { start.await(); if (gate.tryAcquire()) winners.incrementAndGet() } finally { done.countDown() } }.start()
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown(); assertTrue(done.await(5, TimeUnit.SECONDS))
        assertEquals(1, winners.get()); gate.release(); assertTrue(gate.tryAcquire()); gate.release()

        // Safe byte counting across Coil v2, legacy v1, and own-profiles-v1; excludes protected files & siblings.
        val root = tempDir.root.toPath().toRealPath()
        val cacheParent = Files.createDirectory(root.resolve("cache"))
        val filesDir = Files.createDirectory(root.resolve("files"))
        val images = Files.createDirectory(cacheParent.resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY))
        val profiles = Files.createDirectory(cacheParent.resolve("own-profiles-v1"))
        val legacy = Files.createDirectory(cacheParent.resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY))
        Files.write(images.resolve("$keyA.0"), ByteArray(12))
        Files.write(images.resolve("$keyB.1.tmp"), ByteArray(18))
        val journal = Files.writeString(images.resolve("journal"), "libcore.io.DiskLruCache\n1\n1\n2\n\nCLEAN $keyA 12 18\n")
        Files.write(profiles.resolve("101.bin"), ByteArray(40))
        Files.write(profiles.resolve("${"c".repeat(64)}.bin"), ByteArray(50))
        Files.write(profiles.resolve("${"c".repeat(64)}.tmp-1"), ByteArray(10))
        val legacyFile = Files.write(legacy.resolve("$keyA.0"), ByteArray(25))
        val legacyJournal = Files.writeString(legacy.resolve("journal"), "libcore.io.DiskLruCache\n1\n1\n1\n\nCLEAN $keyA 25\n")
        val draft = Files.writeString(filesDir.resolve("draft.txt"), "keep draft")
        val upload = Files.writeString(cacheParent.resolve("upload.tmp"), "keep upload")
        val outside = Files.createDirectory(root.resolve("outside"))
        val keepOutside = Files.writeString(outside.resolve("keep.txt"), "keep outside")
        Files.createSymbolicLink(cacheParent.resolve("unknown-link"), outside)

        val legacyJournalSize = Files.size(legacyJournal)
        val expected = 12L + 18L + Files.size(journal) + 40L + 50L + 10L + 25L + legacyJournalSize
        assertEquals(expected, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), filesDir.toFile()))
        assertFalse(AutoClearCachePolicy.areOwnedCachesCleared(cacheParent.toFile(), filesDir.toFile()))
        val alias = Files.createSymbolicLink(root.resolve("framework-alias"), root)
        assertEquals(expected, AutoClearCachePolicy.safeAppCacheBytes(alias.resolve("cache").toFile(), alias.resolve("files").toFile()))

        // Legacy reclaim removes valid legacy cache without touching current image cache; unsafe entries fail closed.
        AutoClearCachePolicy.clearLegacyImageCache(cacheParent.toFile(), filesDir.toFile())
        assertFalse(Files.exists(legacyFile) || Files.exists(legacy))
        assertEquals(expected - 25L - legacyJournalSize, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), filesDir.toFile()))

        Files.writeString(images.resolve("journal"), "libcore.io.DiskLruCache\n1\n1\n2\n\nCLEAN ../../files/a 1 2\n")
        assertEquals(-1L, AutoClearCachePolicy.safeCacheBytes(images.toFile(), cacheParent.toFile(), filesDir.toFile()))
        Files.delete(images.resolve("journal"))
        val badFile = Files.write(images.resolve("draft.txt"), ByteArray(5))
        assertEquals(-1L, AutoClearCachePolicy.safeCacheBytes(images.toFile(), cacheParent.toFile(), filesDir.toFile()))
        Files.delete(badFile)
        val link = Files.createSymbolicLink(profiles.resolve("999.bin"), keepOutside)
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), filesDir.toFile()))
        Files.delete(link)
        val nested = Files.createDirectory(profiles.resolve("nested"))
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(cacheParent.toFile(), filesDir.toFile()))
        Files.delete(nested)
        assertEquals(-1L, AutoClearCachePolicy.safeAppCacheBytes(Files.createSymbolicLink(root.resolve("cache-alias"), cacheParent).toFile(), filesDir.toFile()))
        val unsafeLegacy = Files.createDirectory(cacheParent.resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY))
        Files.createSymbolicLink(unsafeLegacy.resolve("$keyA.0"), keepOutside)
        AutoClearCachePolicy.clearLegacyImageCache(cacheParent.toFile(), filesDir.toFile())
        assertTrue(Files.exists(unsafeLegacy))
        assertEquals("keep draft", Files.readString(draft)); assertEquals("keep upload", Files.readString(upload)); assertEquals("keep outside", Files.readString(keepOutside))
    }

    @Test
    fun coordinator_orderingVerificationCancellationAndMidFlightSymlinks() {
        val root = tempDir.root.toPath().toRealPath()
        val cache = Files.createDirectory(root.resolve("c-cache"))
        val files = Files.createDirectory(root.resolve("c-files"))
        val images = Files.createDirectory(cache.resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY))
        val profiles = Files.createDirectory(cache.resolve("own-profiles-v1"))
        val draft = Files.writeString(files.resolve("draft.txt"), "keep draft")
        val outside = Files.writeString(root.resolve("outside.txt"), "keep outside")
        fun seed() { Files.write(images.resolve("$keyA.1"), ByteArray(13)); Files.write(profiles.resolve("101.bin"), ByteArray(27)) }
        fun clearDir(dir: Path) = Files.list(dir).use { s -> s.forEach { Files.deleteIfExists(it) } }
        fun owners(calls: MutableList<String>, onPrep: () -> Unit = {}, onProf: () -> Unit = { clearDir(profiles) }, onImg: () -> Unit = { clearDir(images) }, onAv: () -> Boolean = { true }) =
            object : AppCacheCoordinator.Owners {
                override fun prepareImages() { calls += "prepare"; onPrep() }
                override fun clearProfiles() { calls += "profiles"; onProf() }
                override fun clearImages() { calls += "images"; onImg() }
                override fun clearAvatarUrls(): Boolean { calls += "avatars"; return onAv() }
            }

        seed(); val calls = mutableListOf<String>()
        assertEquals(AppCacheCoordinator.Result.CLEARED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(calls, onImg = { clearDir(images); Files.writeString(images.resolve("journal"), "libcore.io.DiskLruCache\n1\n1\n2\n\n") }), { true }, { true }))
        assertEquals(listOf("prepare", "profiles", "images", "avatars"), calls)

        // No-op owners (even zero-byte), failed avatar clear, throwing owner, and unremoved legacy fail.
        Files.write(images.resolve("$keyA.1"), ByteArray(0)); Files.write(profiles.resolve("101.bin"), ByteArray(0))
        assertEquals(AppCacheCoordinator.Result.FAILED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(mutableListOf(), onProf = {}, onImg = {}), { true }, { true }))
        seed(); assertEquals(AppCacheCoordinator.Result.FAILED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(mutableListOf(), onAv = { false }), { true }, { true }))
        seed(); assertEquals(AppCacheCoordinator.Result.FAILED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(mutableListOf(), onImg = { throw IllegalStateException("io") }), { true }, { true }))
        seed(); val legacy = Files.createDirectory(cache.resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY)); Files.write(legacy.resolve("$keyB.0"), ByteArray(10))
        assertEquals(AppCacheCoordinator.Result.FAILED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(mutableListOf()), { true }, { true }))
        seed(); assertEquals(AppCacheCoordinator.Result.CLEARED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(mutableListOf(), onImg = { clearDir(images); AutoClearCachePolicy.clearLegacyImageCache(cache.toFile(), files.toFile()) }), { true }, { true }))

        // Cancellation gates and mid-flight symlink injection abort safely.
        seed(); calls.clear()
        assertEquals(AppCacheCoordinator.Result.CANCELLED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(calls), { false }, { true }))
        assertEquals(listOf("prepare"), calls)
        calls.clear()
        assertEquals(AppCacheCoordinator.Result.CANCELLED, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(calls), { true }, { false }))
        assertEquals(listOf("prepare", "profiles"), calls)
        seed(); calls.clear(); val sym = images.resolve("$keyB.0")
        assertEquals(AppCacheCoordinator.Result.UNSAFE, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(calls, onPrep = { Files.createSymbolicLink(sym, outside) }), { true }, { true }))
        assertEquals(listOf("prepare"), calls); Files.delete(sym)
        seed(); calls.clear()
        assertEquals(AppCacheCoordinator.Result.UNSAFE, AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners(calls, onProf = { clearDir(profiles); Files.createSymbolicLink(sym, outside) }), { true }, { true }))
        assertEquals(listOf("prepare", "profiles"), calls); Files.delete(sym)
        assertEquals("keep draft", Files.readString(draft)); assertEquals("keep outside", Files.readString(outside))
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    @Test
    fun residualImageFilesEmptyJournalAndRealCoilDiskCacheClearCleanly() {
        val root = tempDir.root.toPath().toRealPath()
        val cache = Files.createDirectory(root.resolve("coil-cache"))
        val files = Files.createDirectory(root.resolve("coil-files"))
        val images = Files.createDirectory(cache.resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY))
        val orphan = Files.write(images.resolve("$keyA.0.tmp"), ByteArray(16))
        val emptyJournal = Files.write(images.resolve("journal"), ByteArray(0))
        assertEquals(16L, AutoClearCachePolicy.safeAppCacheBytes(cache.toFile(), files.toFile()))

        val diskCache = coil.disk.DiskCache.Builder()
            .directory(images.toFile())
            .maxSizeBytes(1024L * 1024L)
            .build()
        diskCache.openEditor("https://example.invalid/avatar.png")!!.run {
            Files.writeString(metadata.toNioPath(), "meta")
            Files.write(data.toNioPath(), ByteArray(32))
            commit()
        }
        val owners = object : AppCacheCoordinator.Owners {
            override fun prepareImages() = Unit
            override fun clearProfiles() = Unit
            override fun clearImages() {
                diskCache.clear()
                AutoClearCachePolicy.clearResidualImageCacheFiles(cache.toFile(), files.toFile())
                AutoClearCachePolicy.clearLegacyImageCache(cache.toFile(), files.toFile())
            }
            override fun clearAvatarUrls(): Boolean = true
        }
        assertEquals(
            AppCacheCoordinator.Result.CLEARED,
            AppCacheCoordinator.clear(cache.toFile(), files.toFile(), owners, { true }, { true }),
        )
        assertFalse(Files.exists(orphan))
        assertTrue(Files.exists(emptyJournal))
        assertTrue(AutoClearCachePolicy.areOwnedCachesCleared(cache.toFile(), files.toFile()))
    }

    @Test
    fun lifecycle_installTriggersCooldownManualAndRealProfileStore() {
        for (scenario in listOf("install", "defaults", "enable", "disable", "symlink", "throttle", "failures", "legacy", "manual-busy", "manual-executor", "real-profile")) {
            val dir = Files.createTempDirectory(compiledRoot, "$scenario-")
            URLClassLoader(
                arrayOf(compiledClasses.toUri().toURL(), prodClasses.toUri().toURL(), commonClasses.toUri().toURL(), kotlinStdlib.toUri().toURL()),
                ClassLoader.getSystemClassLoader().parent,
            ).use { loader ->
                try {
                    assertEquals(scenario, "ok", loader.loadClass("fixture.F").getMethod("run", String::class.java, Path::class.java).invoke(null, scenario, dir))
                } catch (e: InvocationTargetException) { throw e.cause ?: e }
            }
        }
    }

    companion object {
        private lateinit var compiledRoot: Path
        private lateinit var compiledClasses: Path
        private lateinit var prodClasses: Path
        private lateinit var commonClasses: Path
        private lateinit var kotlinStdlib: Path

        @JvmStatic @BeforeClass
        fun compileShims() {
            val scratch = Paths.get(System.getProperty("java.io.tmpdir")).toRealPath()
            compiledRoot = Files.createTempDirectory(scratch, "autoclear-shims-")
            compiledClasses = Files.createDirectory(compiledRoot.resolve("classes"))
            prodClasses = Paths.get(AutoClearCache::class.java.protectionDomain.codeSource.location.toURI())
            commonClasses = Paths.get(JavaBean::class.java.protectionDomain.codeSource.location.toURI())
            kotlinStdlib = Paths.get(Pair::class.java.protectionDomain.codeSource.location.toURI())
            val cp = listOf(prodClasses, commonClasses, kotlinStdlib).joinToString(File.pathSeparator)
            val cmd = mutableListOf(Paths.get(System.getProperty("java.home"), "bin/javac").toString(), "--release", "17", "-cp", cp, "-d", compiledClasses.toString())
            for ((rel, src) in SHIMS) {
                val p = compiledRoot.resolve(rel); Files.createDirectories(p.parent); Files.writeString(p, src); cmd += p.toString()
            }
            val proc = ProcessBuilder(cmd).redirectErrorStream(true).start()
            assertEquals(proc.inputStream.readAllBytes().toString(StandardCharsets.UTF_8), 0, proc.waitFor())
        }

        @JvmStatic @AfterClass
        fun cleanupShims() {
            if (::compiledRoot.isInitialized) Files.walk(compiledRoot).use { s -> s.sorted(java.util.Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }

        private val SHIMS = mapOf(
            "android/content/Context.java" to "package android.content; import java.io.File; public class Context { public static final int MODE_PRIVATE=0; public Context getApplicationContext(){return this;} public File getCacheDir(){return null;} public File getFilesDir(){return null;} }",
            "android/content/SharedPreferences.java" to "package android.content; public interface SharedPreferences { String getString(String k,String d); long getLong(String k,long d); Editor edit(); void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l); interface Editor { Editor putLong(String k,long v); boolean commit(); } interface OnSharedPreferenceChangeListener { void onSharedPreferenceChanged(SharedPreferences s,String k); } }",
            "android/app/Activity.java" to "package android.app; public class Activity {}",
            "android/os/Bundle.java" to "package android.os; public class Bundle {}",
            "android/os/SystemClock.java" to "package android.os; public final class SystemClock { public static long now=1000L; public static long elapsedRealtime(){return now;} }",
            "android/app/Application.java" to "package android.app; import android.content.*; import android.os.Bundle; import java.io.File; import java.util.*; public class Application extends Context { public static String process=\"fixture.pkg\"; public static String getProcessName(){return process;} public String getPackageName(){return \"fixture.pkg\";} public File cache,files; public int pathReads; public final fixture.P settings=new fixture.P(), runtime=new fixture.P(); public final List<ActivityLifecycleCallbacks> cbs=new ArrayList<>(); public SharedPreferences getSharedPreferences(String n,int m){return runtime;} public File getCacheDir(){pathReads++;return cache;} public File getFilesDir(){pathReads++;return files;} public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){cbs.add(c);} public void resume(){for(var c:cbs)c.onActivityResumed(new Activity());} public interface ActivityLifecycleCallbacks { void onActivityCreated(Activity a,Bundle b); void onActivityStarted(Activity a); void onActivityResumed(Activity a); void onActivityPaused(Activity a); void onActivityStopped(Activity a); void onActivitySaveInstanceState(Activity a,Bundle b); void onActivityDestroyed(Activity a); } }",
            "fixture/P.java" to "package fixture; import android.content.SharedPreferences; import java.util.*; public final class P implements SharedPreferences { public final Map<String,Object> data=new HashMap<>(); public int reads; public boolean commit=true; public final List<OnSharedPreferenceChangeListener> ls=new ArrayList<>(); public String getString(String k,String d){reads++;return data.containsKey(k)?(String)data.get(k):d;} public long getLong(String k,long d){reads++;return data.containsKey(k)?(Long)data.get(k):d;} public Editor edit(){return new Editor(){public Editor putLong(String k,long v){data.put(k,v);return this;} public boolean commit(){return commit;}};} public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){ls.add(l);} public void change(String k,String v){data.put(k,v);for(var l:ls)l.onSharedPreferenceChanged(this,k);} }",
            "gov/anzong/androidnga/base/util/PreferenceUtils.java" to "package gov.anzong.androidnga.base.util; public final class PreferenceUtils { public static final PreferenceUtils INSTANCE=new PreferenceUtils(); public static android.content.SharedPreferences preferences; public android.content.SharedPreferences getDefaultPreferences(){return preferences;} }",
            "gov/anzong/androidnga/base/util/ThreadUtils.java" to "package gov.anzong.androidnga.base.util; import java.util.*; import java.util.concurrent.atomic.AtomicReference; public final class ThreadUtils { public static final ThreadUtils INSTANCE=new ThreadUtils(); public static final Queue<Runnable> tasks=new ArrayDeque<>(), main=new ArrayDeque<>(); public static boolean reject; private static final Thread UI=Thread.currentThread(); public boolean isMainThread(){return Thread.currentThread()==UI;} public void postOnMainThread(Runnable r){main.add(r);} public static void drainMain(){while(!main.isEmpty())main.remove().run();} public void postOnSubThread(Runnable r){if(reject){reject=false;throw new java.util.concurrent.RejectedExecutionException();}tasks.add(r);} public static void drain()throws Exception{while(!tasks.isEmpty()){Runnable r=tasks.remove();var err=new AtomicReference<Throwable>();Thread t=new Thread(()->{try{r.run();}catch(Throwable e){err.set(e);}});t.start();t.join(5000L);if(t.isAlive()||err.get()!=null)throw new AssertionError(err.get());}} }",
            "coil/memory/MemoryCache.java" to "package coil.memory; public interface MemoryCache { void clear(); }",
            "coil/disk/DiskCache.java" to "package coil.disk; public interface DiskCache { void clear(); }",
            "coil/ImageLoader.java" to "package coil; import coil.disk.DiskCache; import coil.memory.MemoryCache; public interface ImageLoader { MemoryCache getMemoryCache(); DiskCache getDiskCache(); }",
            "coil/Coil.java" to """package coil; import android.app.Application; import android.content.Context; import coil.disk.DiskCache; import coil.memory.MemoryCache; import java.io.IOException; import java.nio.file.*; public final class Coil { public static int gets,memClears,diskClears; public static Runnable beforeGet; public static ImageLoader imageLoader(Context ctx){ if(gov.anzong.androidnga.base.util.ThreadUtils.INSTANCE.isMainThread())throw new AssertionError("UI"); gets++; if(beforeGet!=null){var r=beforeGet;beforeGet=null;r.run();} Application app=(Application)ctx; return new ImageLoader(){ public MemoryCache getMemoryCache(){return ()->memClears++;} public DiskCache getDiskCache(){return ()->{diskClears++; Path d=app.cache.toPath().resolve("image_cache"); try{if(Files.isDirectory(d,LinkOption.NOFOLLOW_LINKS)){try(var s=Files.list(d)){for(Path p:s.toArray(Path[]::new))if(!"journal".equals(p.getFileName().toString()))Files.deleteIfExists(p);} Files.writeString(d.resolve("journal"),"libcore.io.DiskLruCache\n1\n1\n2\n\n");}}catch(IOException e){throw new RuntimeException(e);}};}}; } }""",
            "sp/phone/common/UserManagerImpl.java" to "package sp.phone.common; public final class UserManagerImpl { private static final UserManagerImpl I=new UserManagerImpl(); public static final class Companion{public UserManagerImpl getInstance(){return I;}} public static final Companion Companion=new Companion(); public static int clears; public static UserManagerImpl getInstance(){return I;} public boolean clearAvatarUrl(){clears++;return true;} }",
            "fixture/F.java" to """
                package fixture;
                import android.app.Application; import android.os.SystemClock; import coil.Coil;
                import gov.anzong.androidnga.base.util.*; import gov.anzong.androidnga.util.*;
                import sp.phone.http.bean.ProfileData; import sp.phone.profile.ProfileCacheStore;
                import java.io.*; import java.nio.file.*; import java.util.*; import java.util.concurrent.atomic.AtomicInteger;
                public final class F {
                    static final long MIB=1024L*1024L; static final String KEY=AutoClearCachePolicy.PREFERENCE_KEY;
                    static void req(boolean c,String m){if(!c)throw new AssertionError(m);}
                    static void len(Path p,long n)throws Exception{try(var f=new RandomAccessFile(p.toFile(),"rw")){f.setLength(n);}}
                    public static String run(String s,Path root)throws Exception{
                        Application app=new Application(); app.cache=Files.createDirectory(root.resolve("cache")).toFile(); app.files=Files.createDirectory(root.resolve("files")).toFile();
                        Path imgDir=Files.createDirectory(app.cache.toPath().resolve(AutoClearCachePolicy.IMAGE_CACHE_DIRECTORY)), img=Files.createFile(imgDir.resolve("a".repeat(64)+".1")), draft=Files.writeString(app.files.toPath().resolve("draft.txt"),"keep");
                        PreferenceUtils.preferences=app.settings;
                        if(s.equals("install")){ Application.process="fixture.pkg:other"; AutoClearCache.Companion.install(app); req(app.cbs.isEmpty(),"other"); Application.process="fixture.pkg"; AutoClearCache.Companion.install(app); AutoClearCache.Companion.install(app); req(app.cbs.size()==1,"idem"); return "ok"; }
                        AutoClearCache.Companion.install(app);
                        if(s.equals("defaults")){ for(Object v:new Object[]{null,"0","bad",50}){ if(v==null)app.settings.data.remove(KEY);else app.settings.data.put(KEY,v); int r=app.settings.reads; SystemClock.now+=AutoClearCachePolicy.COOLDOWN_MILLIS+1; app.resume(); req(app.settings.reads==r&&app.pathReads==0,"ui"); ThreadUtils.drain(); req(Coil.gets==0&&app.pathReads==0,"off"); } return "ok"; }
                        if(s.equals("enable")){ len(img,50L*MIB); app.resume(); ThreadUtils.drain(); req(Coil.diskClears==0,"off"); app.settings.change(KEY,"50"); ThreadUtils.drain(); req(Coil.memClears==1&&Coil.diskClears==1&&!Files.exists(img),"wake"); return "ok"; }
                        if(s.equals("legacy")){ Path leg=Files.createDirectory(app.cache.toPath().resolve(AutoClearCachePolicy.LEGACY_IMAGE_CACHE_DIRECTORY)); len(Files.createFile(leg.resolve("b".repeat(64)+".0")),50L*MIB); app.settings.data.put(KEY,"50"); app.resume(); ThreadUtils.drain(); req(Coil.diskClears==1&&!Files.exists(leg)&&!Files.exists(img),"leg"); return "ok"; }
                        if(s.equals("manual-busy")){ app.settings.data.put(KEY,"50"); len(img,50L*MIB); app.resume(); var o=new ArrayList<AppCacheCoordinator.Result>(); AutoClearCache.Companion.clearManually(app,r->{o.add(r);return kotlin.Unit.INSTANCE;}); ThreadUtils.drainMain(); req(o.equals(List.of(AppCacheCoordinator.Result.BUSY)),"busy"); ThreadUtils.drain(); req(Coil.diskClears==1,"auto"); return "ok"; }
                        if(s.equals("manual-executor")){ var o=new ArrayList<AppCacheCoordinator.Result>(); ThreadUtils.reject=true; AutoClearCache.Companion.clearManually(app,r->{o.add(r);return kotlin.Unit.INSTANCE;}); ThreadUtils.drainMain(); req(o.equals(List.of(AppCacheCoordinator.Result.FAILED)),"rej"); o.clear(); AutoClearCache.Companion.clearManually(app,r->{o.add(r);return kotlin.Unit.INSTANCE;}); ThreadUtils.drain(); ThreadUtils.drainMain(); req(o.equals(List.of(AppCacheCoordinator.Result.CLEARED))&&sp.phone.common.UserManagerImpl.clears==1,"rec"); return "ok"; }
                        if(s.equals("real-profile")){ String id=ProfileCacheStore.Companion.identityKey("https://example.invalid","101","cid"); ProfileData p=new ProfileData(); p.setUid("101"); p.setUserName("u"); var st=new ProfileCacheStore(app.cache); var sum=ProfileCacheStore.ProfileSummary.Companion.fromProfileData(p,id); req(st.save(sum),"save"); Path rec=app.cache.toPath().resolve("own-profiles-v1").resolve(id+".bin"); var mc=new AtomicInteger(); ProfileCacheStore.Companion.registerMemoryClearer(mc::incrementAndGet); long ep=ProfileCacheStore.Companion.captureEpoch(); var o=new ArrayList<AppCacheCoordinator.Result>(); AutoClearCache.Companion.clearManually(app,r->{o.add(r);return kotlin.Unit.INSTANCE;}); ThreadUtils.drain(); ThreadUtils.drainMain(); req(o.equals(List.of(AppCacheCoordinator.Result.CLEARED))&&!Files.exists(rec)&&mc.get()==1&&!st.saveIfEpoch(sum,ep,()->true),"man"); req(st.save(sum),"reb"); len(img,50L*MIB-Files.size(rec)-Files.size(imgDir.resolve("journal"))); app.settings.data.put(KEY,"50"); app.resume(); ThreadUtils.drain(); req(!Files.exists(rec)&&!Files.exists(img)&&mc.get()==2&&Files.readString(draft).equals("keep"),"auto"); return "ok"; }
                        app.settings.data.put(KEY,"50"); len(img,50L*MIB);
                        if(s.equals("disable")) Coil.beforeGet=()->app.settings.data.put(KEY,"0");
                        if(s.equals("symlink")) Coil.beforeGet=()->{try{Files.createSymbolicLink(imgDir.resolve("b".repeat(64)+".1"),draft);}catch(Exception e){throw new RuntimeException(e);}};
                        if(s.equals("throttle")){ len(img,1L); for(int i=0;i<5;i++)app.resume(); req(ThreadUtils.tasks.size()==1,"1w"); ThreadUtils.drain(); len(img,50L*MIB); app.resume(); req(ThreadUtils.tasks.isEmpty(),"mono"); SystemClock.now+=AutoClearCachePolicy.COOLDOWN_MILLIS+1; app.resume(); ThreadUtils.drain(); req(Coil.diskClears==0,"pers"); app.runtime.data.put("last_attempt_at",System.currentTimeMillis()-AutoClearCachePolicy.COOLDOWN_MILLIS-1000L); SystemClock.now+=AutoClearCachePolicy.COOLDOWN_MILLIS+1; app.resume(); ThreadUtils.drain(); req(Coil.diskClears==1&&!Files.exists(img),"exp"); return "ok"; }
                        if(s.equals("failures")){ app.runtime.commit=false; app.resume(); ThreadUtils.drain(); req(Coil.diskClears==0&&Files.exists(img),"cf"); app.runtime.commit=true; app.runtime.data.clear(); ThreadUtils.reject=true; SystemClock.now+=AutoClearCachePolicy.COOLDOWN_MILLIS+1; app.resume(); req(ThreadUtils.tasks.isEmpty(),"rj"); SystemClock.now+=AutoClearCachePolicy.COOLDOWN_MILLIS+1; app.resume(); ThreadUtils.drain(); req(Coil.diskClears==1,"ok"); return "ok"; }
                        app.resume(); ThreadUtils.drain(); req(Coil.diskClears==0&&Files.exists(img)&&Files.readString(draft).equals("keep"),"cancel"); return "ok";
                    }
                }
            """,
        )
    }
}
