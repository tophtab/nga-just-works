package gov.anzong.androidnga.core.corebuild;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.io.InputStream;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;


import gov.anzong.androidnga.core.HtmlStyleSheets;
import gov.anzong.androidnga.core.data.AttachmentData;
import gov.anzong.androidnga.core.data.CommentData;
import gov.anzong.androidnga.core.data.HtmlData;

/**
 * Complete offline read-page export, not a handwritten decoder facsimile. Runs the actual
 * HtmlConvertFactory bytecode -> ForumDecoder -> HtmlBuilder -> HtmlCommentBuilder, and the exact
 * production template/style assets. The isolated loader replaces only Android asset access and
 * TextUtils.isEmpty; it does not shadow those classes for the remaining test suite.
 */
public class MiuixReadPageFixtureTest {
    private static final String FACTORY = "gov.anzong.androidnga.core.HtmlConvertFactory";
    private static final String CORE_BUILD = "gov.anzong.androidnga.core.corebuild.";
    private static final String FILE_UTILS = "gov.anzong.androidnga.common.util.FileUtils";
    private static final String TEXT_UTILS = "android.text.TextUtils";
    private static final String AUTHOR = "Post by [uid=42]我自横刀[/uid] (2022-09-24 17:19)";
    private static final String QUOTE = "[quote][b]" + AUTHOR + ":[/b]";
    private static final String TOPIC = "[b]Reply to [tid=100001]Topic[/tid] " + AUTHOR + "[/b]";
    private static final String PID = "[b]Reply to [pid=50120,100001,7]Reply[/pid] " + AUTHOR + "[/b]";
    private static final String SOURCE = QUOTE + "<br/>Q_BODY_A<br/><br/>Q_BODY_B[/quote]"
            + "[quote][b]Post by [uid=42]我自横刀[/uid]\n(2022-09-24 17:19):[/b]<br/>Q_HEADER_LF_BODY[/quote]"
            + "[quote][b]" + AUTHOR + ":[/b][/quote]"
            + "[size=142]" + QUOTE + "<br/>Q_SIZED_A<br/><br/>Q_SIZED_B[/quote][/size]"
            + "[collapse=反色验证]COLLAPSE_BODY[collapse=内层]INNER_COLLAPSE_BODY[/collapse][/collapse]";
    // Explicitly synthetic; no claim that these double/triple separators were captured from
    // the user's latest page. Zero-break partners isolate extra inline line boxes from CSS gaps.
    private static final String[] BOUNDARY_RUNS = {"", "<br/><br/>", "<BR /><br><br/>"};
    private static final String[] BOUNDARY_SUFFIXES = {"0", "2", "3"};
    private static final String BOUNDARY_SOURCE = syntheticQuote("Q0", BOUNDARY_RUNS[0])
            + syntheticQuote("Q2", BOUNDARY_RUNS[1]) + syntheticQuote("Q3", BOUNDARY_RUNS[2])
            + "[size=142]" + syntheticQuote("QS0", BOUNDARY_RUNS[0])
            + syntheticQuote("QS2", BOUNDARY_RUNS[1]) + syntheticQuote("QS3", BOUNDARY_RUNS[2]) + "[/size]"
            + "[quote]NESTED_OUTER_A<br/><br/>" + QUOTE
            + "<br/>[/quote]<br/><br/>NESTED_OUTER_B[/quote]";

    private static String syntheticProse(String id) {
        return id + "_A<br/><br/>" + id + "_B<br/><br/><br/>" + id + "_C";
    }

    private static String syntheticQuote(String id, String breaks) {
        return QUOTE + breaks + syntheticProse(id) + "[/quote]";
    }

    private File root() throws Exception {
        File root = new File(".").getCanonicalFile();
        while (root != null && !new File(root, "lib_core/src/main/assets/html").isDirectory()) root = root.getParentFile();
        assertNotNull("Cannot locate repository assets", root);
        return root;
    }

    private String asset(File root, String name) throws Exception {
        return new String(Files.readAllBytes(new File(root,
                "lib_core/src/main/assets/html/" + name).toPath()), StandardCharsets.UTF_8);
    }

    private HtmlData data(boolean miuix, boolean dark, int textSize) {
        HtmlData data = HtmlData.create(SOURCE, "https://forum.example/");
        data.setMiuixStyle(miuix);
        data.setDarkMode(dark);
        data.setTextSize(textSize); // Real input; current converter does not serialize this as CSS.
        data.setAttachmentsPrefix("https://fixture.invalid/attachments");
        List<CommentData> comments = new ArrayList<>();
        comments.add(comment("PID头被移除", PID + "<br/>C_PID_A<br/><br/>C_PID_B"));
        comments.add(comment("菲律宾家政服务员", TOPIC + "<br/>次奥，这哪是常州，明明是我大江阴的车管所<br/>啊！"));
        comments.add(comment("三杯芬达wss", TOPIC + "\n每个论坛都发一遍?"));
        // Historical author string is frozen so the classic final-HTML hash stays comparable.
        // Its old "legitimate" label no longer defines the structural-prefix spacing contract.
        comments.add(comment("合法额外空行", TOPIC + "<br/><br/>C_EXTRA_A<br/><br/>C_EXTRA_B"));
        comments.add(comment("引用内正文", QUOTE + "<br/>C_QUOTE_A<br/><br/>C_QUOTE_B[/quote]"));
        comments.add(comment("没有元信息的空行", "<br/>C_PLAIN_A<br/><br/>C_PLAIN_B"));
        comments.add(comment("用户名很长需要在窄屏正常折行而不是横向溢出 $1 \\ & <安全>", "C_LONG_A<br/><br/>C_LONG_B"));
        CommentData noTime = comment("缺少时间", "C_NO_TIME_A");
        noTime.setPostTime(null);
        comments.add(noTime);
        data.setCommentList(comments);
        AttachmentData attachment = new AttachmentData();
        attachment.setAttachUrl("offline-avatar.png");
        attachment.setThumb("0");
        data.setAttachmentList(Arrays.asList(attachment));
        return data;
    }

    private HtmlData boundaryData(boolean miuix, boolean dark, int textSize) {
        HtmlData data = HtmlData.create(BOUNDARY_SOURCE, "https://forum.example/");
        data.setMiuixStyle(miuix);
        data.setDarkMode(dark);
        data.setTextSize(textSize);
        data.setAttachmentsPrefix("https://fixture.invalid/attachments");
        List<CommentData> comments = new ArrayList<>();
        for (String family : new String[]{"P", "T", "M", "C"}) {
            for (int i = 0; i < BOUNDARY_RUNS.length; i++) {
                String id = family + BOUNDARY_SUFFIXES[i];
                String breaks = BOUNDARY_RUNS[i];
                String source;
                switch (family) {
                    case "P": source = PID + breaks + syntheticProse(id); break;
                    case "T": source = TOPIC + breaks + syntheticProse(id); break;
                    case "M": source = QUOTE + breaks + "[/quote]" + breaks + syntheticProse(id); break;
                    default: source = syntheticQuote(id, breaks); break;
                }
                comments.add(comment("合成边界 " + id, source));
            }
        }
        comments.add(comment("正文前导空行保护", "<br/><br/>" + syntheticProse("PLAIN")));
        comments.add(comment("带属性BR保护", PID + "<br class='body-break'/><br/>" + syntheticProse("ATTR")));
        comments.add(comment("未识别头保护", "[quote][b]Post by Alice (not-a-date)[/b]"
                + "<br/><br/><br/>" + syntheticProse("UNKNOWN") + "[/quote]"));
        data.setCommentList(comments);
        data.setAttachmentList(new ArrayList<AttachmentData>());
        return data;
    }

    private CommentData comment(String author, String source) {
        CommentData comment = new CommentData();
        comment.setAuthor(author);
        comment.setPostTime("2022-09-28 01:31");
        comment.setContent(source);
        return comment;
    }

    /** Load real entry/builders against isolated Android boundaries; never rewrite their bytecode. */
    private URLClassLoader factoryLoader(File root, Path work) throws Exception {
        Path sources = work.resolve("sources");
        Path classes = work.resolve("classes");
        Files.createDirectories(sources);
        Files.createDirectories(classes);
        String escapedRoot = root.getCanonicalPath().replace("\\", "\\\\").replace("\"", "\\\"");
        Path fileUtils = sources.resolve("gov/anzong/androidnga/common/util/FileUtils.java");
        Files.createDirectories(fileUtils.getParent());
        Files.write(fileUtils, ("package gov.anzong.androidnga.common.util; public final class FileUtils {"
                + " public static String readAssetToString(String name) { try { return java.nio.file.Files.readString("
                + "java.nio.file.Path.of(\"" + escapedRoot + "/lib_core/src/main/assets\", name), java.nio.charset.StandardCharsets.UTF_8);"
                + " } catch (java.io.IOException e) { throw new IllegalStateException(e); } }}").getBytes(StandardCharsets.UTF_8));
        Path textUtils = sources.resolve("android/text/TextUtils.java");
        Files.createDirectories(textUtils.getParent());
        Files.write(textUtils, ("package android.text; public final class TextUtils {"
                + " public static boolean isEmpty(CharSequence value) { return value == null || value.length() == 0; }}")
                .getBytes(StandardCharsets.UTF_8));
        Path javac = new File(System.getProperty("java.home"), "bin/javac").toPath();
        assertTrue("Fixture export must run on the project's JDK, not a JRE", Files.isRegularFile(javac));
        Process compiler = new ProcessBuilder(javac.toString(), "--release", "17", "-d",
                classes.toString(), fileUtils.toString(), textUtils.toString())
                .redirectErrorStream(true).start();
        String diagnostics = new String(compiler.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("Compile only Android-boundary adapters: " + diagnostics, 0, compiler.waitFor());
        ClassLoader parent = MiuixReadPageFixtureTest.class.getClassLoader();
        return new URLClassLoader(new URL[]{classes.toUri().toURL()}, parent) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                synchronized (this) {
                    boolean production = FACTORY.equals(name) || name.startsWith(CORE_BUILD);
                    if (!production && !FILE_UTILS.equals(name) && !TEXT_UTILS.equals(name)) {
                        return super.loadClass(name, resolve);
                    }
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        if (!production) loaded = findClass(name);
                        else {
                            String resource = name.replace('.', '/') + ".class";
                            try (InputStream input = parent.getResourceAsStream(resource)) {
                                if (input == null) throw new ClassNotFoundException(resource);
                                byte[] bytecode = input.readAllBytes();
                                loaded = defineClass(name, bytecode, 0, bytecode.length);
                            } catch (java.io.IOException e) { throw new ClassNotFoundException(name, e); }
                        }
                    }
                    if (resolve) resolveClass(loaded);
                    return loaded;
                }
            }
        };
    }

    private String convert(URLClassLoader loader, File root, HtmlData data) throws Exception {
        String originalSource = data.getRawData();
        List<String> sourceComments = new ArrayList<>();
        for (CommentData comment : data.getCommentList()) sourceComments.add(comment.getContent());
        String html = (String) loader.loadClass(FACTORY).getMethod("convert", HtmlData.class, List.class)
                .invoke(null, data, new ArrayList<String>());
        assertEquals("Presentation must preserve editable source", originalSource, data.getRawData());
        for (int i = 0; i < sourceComments.size(); i++) assertEquals(sourceComments.get(i), data.getCommentList().get(i).getContent());
        return html;
    }

    private void export(File root, Path evidence, URLClassLoader loader, boolean miuix, boolean dark, int textSize) throws Exception {
        HtmlData data = data(miuix, dark, textSize);
        String name = (miuix ? "miuix" : "classic") + "-read-" + (dark ? "dark" : "light") + "-input" + textSize;
        String androidHtml = convert(loader, root, data);
        assertTrue("Full HtmlBuilder path includes the real attachment button", androidHtml.contains("displayImg("));
        assertTrue("Fixture must contain literal source BRs", androidHtml.contains("<br/><br/>Q_BODY_B"));
        assertTrue("Raw LF is not silently replaced by the final converter", androidHtml.contains("\n每个论坛都发一遍?"));
        assertTrue("Production BBCode font input, not a body-only override", androidHtml.contains("font-size:142%"));
        exportHtml(root, evidence, miuix, dark, name, SOURCE, androidHtml);
    }

    private void exportHtml(File root, Path evidence, boolean miuix, boolean dark,
            String name, String source, String androidHtml) throws Exception {
        String theme = HtmlStyleSheets.select(dark, miuix);
        assertTrue(androidHtml.contains("file:///android_asset/html/" + theme));
        Files.write(evidence.resolve(name + ".android.html"), androidHtml.getBytes(StandardCharsets.UTF_8));
        Files.write(evidence.resolve(name + ".source.txt"), source.getBytes(StandardCharsets.UTF_8));
        String offline = androidHtml
                .replace("<meta charset=\"utf-8 \">", "<meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
                .replace("<script type=\"text/javascript\" src=\"file:///android_asset/html/script.js\"></script>",
                        "<script type=\"text/javascript\">" + asset(root, "script.js") + "</script>")
                .replace("<link rel='stylesheet' type='text/css' href='file:///android_asset/html/style.css'/>",
                        "<style>" + asset(root, "style.css") + "</style>")
                .replace("<link rel='stylesheet' type='text/css' href='file:///android_asset/html/" + theme + "'/>",
                        "<style>" + asset(root, theme) + "</style>")
                .replace(" onload='javascript:modifyEmotionSize()'", "")
                .replace("file:///android_asset/default_avatar.png", "offline-avatar.png")
                .replace("https://fixture.invalid/attachments/offline-avatar.png", "offline-avatar.png");
        // No typography/margins/body HTML are rewritten. Only local packaging/native-only onload differs.
        assertFalse(offline.contains("file:///android_asset"));
        Files.write(evidence.resolve(name + ".html"), offline.getBytes(StandardCharsets.UTF_8));
    }

    @Test public void exportFinalReadPagesForBothThemesAndRealTextSizeInputs() throws Exception {
        File root = root();
        Path evidence = new File(root, ".hermes/evidence/miuix-readpage-spacing").toPath();
        Files.createDirectories(evidence);
        try (URLClassLoader loader = factoryLoader(root, evidence.resolve("runtime-boundaries"))) {
            for (boolean dark : new boolean[]{false, true}) {
                export(root, evidence, loader, true, dark, 24);
                export(root, evidence, loader, true, dark, 34);
                export(root, evidence, loader, false, dark, 24);
            }
        }
        Files.copy(new File(root, "nga_phone_base_3.0/src/main/assets/default_avatar.png").toPath(),
                evidence.resolve("offline-avatar.png"), StandardCopyOption.REPLACE_EXISTING);
        Files.write(evidence.resolve("manifest.json"), ("{\"producer\":\"HtmlConvertFactory.convert -> ForumDecoder + HtmlBuilder\","
                + "\"pageCount\":6,\"commentCasesPerMiuixPage\":8,\"textSizeInputs\":[24,34],\"bbcodePercent\":142,"
                + "\"nativeWebViewTextZoomVerified\":false,\"noBodyFontOverride\":true,"
                + "\"commentCases\":[\"stripped-pid-br\",\"topic-quote-only-br\",\"topic-literal-lf\","
                + "\"structural-double-br\",\"quote-body-br\",\"plain-legitimate-blank\",\"long-author\",\"missing-time\"]}")
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test public void exportSyntheticStructuralBoundaryReadPagesForBothThemes() throws Exception {
        File root = root();
        Path evidence = new File(root, ".hermes/evidence/miuix-readpage-boundary").toPath();
        Files.createDirectories(evidence);
        int pageCount = 0;
        try (URLClassLoader loader = factoryLoader(root, evidence.resolve("runtime-boundaries"))) {
            for (boolean dark : new boolean[]{false, true}) {
                for (boolean miuix : new boolean[]{true, false}) {
                    for (int textSize : miuix ? new int[]{24, 34} : new int[]{24}) {
                        HtmlData data = boundaryData(miuix, dark, textSize);
                        String name = (miuix ? "miuix" : "classic") + "-boundary-"
                                + (dark ? "dark" : "light") + "-input" + textSize;
                        String androidHtml = convert(loader, root, data);
                        assertTrue("Real BBCode inline font wrapper must remain in the final page",
                                androidHtml.contains("font-size:142%"));
                        assertTrue(androidHtml.contains("Q2_A") && androidHtml.contains("Q3_A")
                                && androidHtml.contains("M2_A") && androidHtml.contains("M3_A"));
                        exportHtml(root, evidence, miuix, dark, name, BOUNDARY_SOURCE, androidHtml);
                        pageCount++;
                    }
                }
            }
        }
        Files.copy(new File(root, "nga_phone_base_3.0/src/main/assets/default_avatar.png").toPath(),
                evidence.resolve("offline-avatar.png"), StandardCopyOption.REPLACE_EXISTING);
        Files.write(evidence.resolve("manifest.json"), ("{\"producer\":\"HtmlConvertFactory.convert -> ForumDecoder + HtmlBuilder\","
                + "\"synthetic\":true,\"latestUserCapture\":false,\"pageCount\":" + pageCount + ","
                + "\"commentCaseCount\":" + boundaryData(true, false, 24).getCommentList().size() + ","
                + "\"boundaryFamilies\":[\"Q\",\"QS\",\"P\",\"T\",\"M\",\"C\"],"
                + "\"bareBreakInputs\":[0,2,3],\"textSizeInputs\":[24,34],\"bbcodePercent\":142,"
                + "\"nativeWebViewTextZoomVerified\":false,\"noBodyFontOverride\":true}")
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test public void currentTextSizeInputDoesNotSerializeAFontOverrideIntoFinalReadPage() throws Exception {
        File root = root();
        Path evidence = new File(root, ".hermes/evidence/miuix-readpage-spacing").toPath();
        Files.createDirectories(evidence);
        try (URLClassLoader loader = factoryLoader(root, evidence.resolve("runtime-boundaries"))) {
            // Characterization, not an assertion that large-font accessibility is verified.
            assertEquals(convert(loader, root, data(true, false, 24)), convert(loader, root, data(true, false, 34)));
        }
    }
}