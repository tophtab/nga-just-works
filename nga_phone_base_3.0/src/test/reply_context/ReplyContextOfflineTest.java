import java.util.*;
import java.util.function.BooleanSupplier;
import sp.phone.replycontext.ReplyHeaderReference;
import sp.phone.replycontext.ReplyHeaderReference.Target;
import sp.phone.replycontext.ReplyContextBody;
import sp.phone.replycontext.ReplyContextCoordinator;
import sp.phone.replycontext.ReplyContextOrigin;

/** Synthetic, isolated fixtures; these are NOT the live floor-29/PID response. */
public final class ReplyContextOfflineTest {
    private static int assertions;
    private static final int TID = 48095149;
    private static String head(String address) {
        return "[b]Reply to [pid=" + address + "]Reply[/pid] Post by [uid=8]甲[/uid] (2026-12-14 10:00)[/b]";
    }
    private static void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
    }
    private static Target ref(String source) { return ReplyHeaderReference.find(source, TID, 2029); }
    private static Target target(int pid) { return new Target(TID, pid, 1); }
    private static ReplyContextBody body(Target target) {
        return new ReplyContextBody(target, "<p>直接父楼</p><a href='read.php?pid=81&amp;tid=" + TID + "'>原链接</a>",
                Arrays.asList("parent-image", "same-image"), "原回复");
    }
    private static void headers() {
        Target found = ref(head("1028," + TID + ",2") + "<br/><br/>第29楼自己的正文");
        check(found != null && found.pid == 1028 && found.tid == TID && found.pageHint == 2,
                "a complete header-only reply must identify its direct parent exactly");
        check(ref(head("1028") + "\n自己的正文").equals(target(1028)), "PID-only target uses current TID");
        check(ref(head("1028").replace("[b]", "<B>").replace("[/b]", "</B>")) != null,
                "bare HTML reply dialect is accepted without editing source");
        check(ref("[b]回应 [pid=1028," + TID + ",2]回复[/pid] 发表者 甲 (2026-12-14)[/b]正文") != null,
                "Chinese reply metadata is recognized");
        String quoteHead = "[quote][pid=1028," + TID + ",2]Reply[/pid] [b]Post by 甲 (2026-12-14 10:00):[/b]";
        check(ref(quoteHead + "<br/>\n[/quote]自己的正文") != null, "empty metadata quote needs direct-parent content");
        check(ref(quoteHead + "已有引用正文[/quote]自己的正文") == null, "never duplicate an existing quoted body");
        check(ref(head("1028") + "[quote]已有引用[/quote]") == null, "explicit existing quote fails closed");
        check(ref("正文\n" + head("1028")) == null, "inline prose is not a direct-parent header");
        check(ref("[code]" + head("1028") + "[/code]") == null, "code samples are not reply targets");
        check(ref(head("2029")) == null, "self-target does not load or recurse");
        check(ref(head("2147483648")) == null, "overflow PID must not be normalized");
        check(ref(head("-7")) == null && ref(head("12x")) == null, "malformed PID is rejected");
        check(ref(head("1028,0,2")) == null && ref(head("1028," + TID + ",0")) == null,
                "malformed explicit TID/page is not repaired");
        check(ref(head("1028").replace(" (2026-12-14 10:00)", "")) == null, "incomplete metadata is not guessed");
        check(ref("[b]Reply to [Reply] Post by 甲 (2026-12-14 10:00)[/b]") == null, "unnavigable header is not fabricated");
        check(ref(head("1028").replace("[uid=8]甲[/uid]", "甲[b]fake[/b]")) == null,
                "nickname containing structural delimiters outside protected UID must fail closed");
        String nickname = "[uid=8]甲<br/><b>Reply to [pid=99]Reply[/pid] Post by 乙 (2026-12-14 09:00)</b>[/uid]";
        check(ref(head("1028").replace("[uid=8]甲[/uid]", nickname)).pid == 1028,
                "UID nickname is opaque, not another parent");
        Target root = ref(head("0," + TID + ",1"));
        check(root != null && root.pid == 0 && root.tid == TID, "explicit root identity remains PID zero");
        check(ref("[b]Reply to [tid=" + TID + "]Topic[/tid] Post by 甲 (2026-12-14)[/b]正文").pid == 0,
                "explicit topic target resolves only the actual root");
        check(ref("[b]Reply to [pid=1028]Reply[/pid] Post by " + "很长的未闭合名字".repeat(12000)) == null,
                "an oversized malformed header must fail closed without regex stack overflow");
    }
    private static void document() {
        String original = "<!doctype html><html><body onload='real()'><div class='quote post-meta-only'><div class='post-meta'>原回复头<a href='read.php?pid=1028&amp;tid=" + TID + "'>原链接</a></div></div><p>自己的正文</p></body></html>";
        List<String> images = new ArrayList<>(Arrays.asList("same-image", "child-image"));
        ReplyContextBody context = body(target(1028));
        String display = context.attachTo(original);
        check(display.contains("直接父楼") && display.contains("自己的正文"), "display includes parent and child");
        check(count(display, "class='quote") == 1, "reply metadata and parent must share one outer quote");
        int quoteStart = display.indexOf("class='quote");
        int parentStart = display.indexOf("class='reply-context-body'");
        int quoteEnd = display.indexOf("</div><p>自己的正文");
        check(quoteStart >= 0 && parentStart > quoteStart && quoteEnd > parentStart,
                "parent body remains inside the source quote and child prose stays outside");
        check(display.indexOf("原回复头") < parentStart, "existing byline and link remain before the parent body");
        check(!display.contains("回复原文") && !display.contains("post-meta-label"), "merged replies have no second label");
        String nested = "<body>\n<div class=\"other quote\"><div class='post-meta'><div>作者</div>时间</div></div>回复</body>";
        String nestedDisplay = context.attachTo(nested);
        check(nestedDisplay.contains("时间</div><div class='reply-context-body'") && nestedDisplay.endsWith("</div></div>回复</body>"),
                "match the closing tag of the outer quote across nested elements");
        String title = "<div class='title'>自己的标题</div><br>";
        String titled = original.replace("<div class='quote", title + "<div class='quote");
        check(context.attachTo(titled).equals(display.replace("<div class='quote", title + "<div class='quote")),
                "subject remains before the single reply card");
        String linked = "<body><div class='quote' ><a href='read.php?pid=1028'>Reply</a> <b>Post by 甲</b></div>我的回复</body>";
        String linkedDisplay = context.attachTo(linked);
        check(linkedDisplay.startsWith(linked.substring(0, linked.indexOf("</div>")) + "<div class='reply-context-body'")
                && linkedDisplay.endsWith("</div></div>我的回复</body>"), "keep the link and classic attribution together above the parent");
        String classicTopic = "<body><b>Reply to <a href='read.php?tid=42'>Topic</a> Post by 甲 (2026-12-14)</b>我的回复</body>";
        String mergedTopic = context.attachTo(classicTopic);
        check(mergedTopic.contains("<div class='quote'><b>Reply to ") && mergedTopic.contains("</b><div class='reply-context-body'")
                && mergedTopic.endsWith("</div></div>我的回复</body>"), "classic topic attribution and source share one box");
        String broken = "<body><div class='quote'><div>回复头</div>残缺</body>";
        check(context.attachTo(broken).equals(broken), "leave an unbalanced quote intact");
        String fallback = context.attachTo("<body>自己的正文</body>");
        check(count(fallback, "class='quote") == 1 && fallback.contains("原回复") && fallback.contains("直接父楼")
                        && fallback.endsWith("</div></div>自己的正文</body>"),
                "a document without a rendered header still gets one card");
        check(context.attachTo(fallback).equals(fallback), "no duplicate fallback card");
        check(display.indexOf("原回复头") < display.indexOf("直接父楼") && display.indexOf("直接父楼") < display.indexOf("自己的正文"),
                "parent context follows existing metadata without moving child prose");
        check(display.contains("onload='real()'") && display.contains("read.php?pid=1028&amp;tid=" + TID),
                "original document attributes and links are unchanged");
        check(original.indexOf("直接父楼") < 0, "original HTML is not overwritten");
        check(context.attachTo(original).equals(display) && context.attachTo(display).equals(display), "repeat binding is idempotent");
        check(context.imageUrls(images).equals(Arrays.asList("same-image", "child-image", "parent-image")), "display image index is a deduplicated copy");
        check(images.equals(Arrays.asList("same-image", "child-image")), "original image index is untouched");
        check(context.attachTo(null) == null && context.attachTo("no HTML body").equals("no HTML body"), "missing document is not manufactured");
        String classic = "<html><body><div class='quote'><b>真实回复头</b></div><p>自己的正文</p></body></html>";
        String classicDisplay = context.attachTo(classic);
        check(classicDisplay.indexOf("真实回复头") < classicDisplay.indexOf("直接父楼")
                && classicDisplay.indexOf("class='reply-context-body'") > classicDisplay.indexOf("class='quote")
                && classicDisplay.endsWith("</div></div><p>自己的正文</p></body></html>"), "classic uses the same single-card attachment path");
    }
    private static int count(String source, String token) {
        int count = 0, from = 0;
        while ((from = source.indexOf(token, from)) >= 0) { count++; from += token.length(); }
        return count;
    }
    private static final class Port implements ReplyContextCoordinator.Source {
        Map<Target, ReplyContextBody> originals = new HashMap<>();
        Set<Target> presentOriginals = new HashSet<>();
        ReplyContextCoordinator.Result<Map<Target, ReplyContextBody>> cacheCallback;
        List<Target> loads = new ArrayList<>();
        List<ReplyContextCoordinator.Result<ReplyContextBody>> loadCallbacks = new ArrayList<>();
        int cacheReads;
        public ReplyContextCoordinator.Original original(Target target) {
            return new ReplyContextCoordinator.Original(presentOriginals.contains(target), originals.get(target));
        }
        public void cached(Set<Target> targets, ReplyContextCoordinator.Result<Map<Target, ReplyContextBody>> result) {
            cacheReads++; cacheCallback = result;
        }
        public void load(Target target, ReplyContextCoordinator.Result<ReplyContextBody> result) {
            loads.add(target); loadCallbacks.add(result);
        }
        void cached(Map<Target, ReplyContextBody> values) { cacheCallback.complete(values); }
        void loaded(int i, ReplyContextBody value) { loadCallbacks.get(i).complete(value); }
    }
    private static ReplyContextCoordinator coordinator(Port port, boolean[] current, boolean[] foreground, List<Target> changed, Target... targets) {
        return new ReplyContextCoordinator(new LinkedHashSet<>(Arrays.asList(targets)), port,
                () -> current[0], () -> foreground[0], changed::add);
    }
    private static void policies() {
        Object originalPage = new Object(), anotherPage = new Object();
        check(ReplyContextOrigin.canLoadExternally(originalPage), "normal current-account page permits exact lookup");
        ReplyContextOrigin.unverified(originalPage);
        check(!ReplyContextOrigin.canLoadExternally(originalPage) && ReplyContextOrigin.canLoadExternally(anotherPage),
                "legacy alternate-account page stays excluded by response identity, including reader handoff");
        Target a = target(1), b = target(2), c = target(3), d = target(4);
        boolean[] current = {true}, foreground = {true};
        List<Target> changed = new ArrayList<>();
        Port port = new Port(); port.presentOriginals.add(a); port.originals.put(a, body(a));
        ReplyContextCoordinator resolver = coordinator(port, current, foreground, changed, a);
        check(resolver.getOrRequest(a) == port.originals.get(a), "original page wins synchronously");
        check(port.cacheReads == 0 && port.loads.isEmpty(), "original-page hit performs no I/O");
        Port empty = new Port(); empty.presentOriginals.add(a);
        resolver = coordinator(empty, current, foreground, changed, a);
        check(resolver.getOrRequest(a) == null && empty.cacheReads == 0, "known empty/blocked original must not be bypassed");
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a, b);
        resolver.getOrRequest(a); resolver.getOrRequest(a); resolver.getOrRequest(b);
        check(port.cacheReads == 1 && port.loads.isEmpty(), "one cache batch before any network load");
        port.cached(Collections.singletonMap(a, body(a)));
        check(resolver.getOrRequest(a) != null && port.loads.equals(Arrays.asList(b)), "cache hit wins; only the uncached visible target loads");
        port.loaded(0, body(b));
        for (int i=0; i<20; i++) resolver.getOrRequest(b);
        check(port.loads.size() == 1 && resolver.getOrRequest(b) != null, "same PID requests deduplicate across bindings");
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a, b, c, d);
        for (Target t : Arrays.asList(a,b,c,d)) resolver.getOrRequest(t);
        port.cached(Collections.emptyMap());
        check(port.loads.equals(Arrays.asList(a)), "one parent request at a time");
        port.loaded(0, null); check(port.loads.equals(Arrays.asList(a,b)), "failure proceeds serially without retrying");
        port.loaded(1, body(b)); check(port.loads.equals(Arrays.asList(a,b,c)), "third unique parent uses final budget slot");
        port.loaded(2, body(c)); resolver.getOrRequest(d); resolver.resume();
        check(port.loads.size() == 3 && resolver.getOrRequest(d) == null, "hard three-PID page budget prevents a request storm");
        check(resolver.getOrRequest(a) == null, "failed parent has no invented body");
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a);
        resolver.getOrRequest(a); foreground[0] = false; port.cached(Collections.emptyMap());
        check(port.loads.isEmpty(), "cache completion offscreen cannot start network");
        foreground[0] = true; resolver.resume(); check(port.loads.size() == 1, "resume may start only the existing visible request");
        current[0] = false; int notices = changed.size(); port.loaded(0, body(a));
        check(resolver.getOrRequest(a) == null && notices == changed.size(), "stale account/page callback cannot display or notify");
        current[0] = true;
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a);
        resolver.getOrRequest(a); port.cached(Collections.emptyMap()); port.loaded(0, body(b));
        check(resolver.getOrRequest(a) == null, "wrong exact PID/TID body is rejected");
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a);
        resolver.getOrRequest(a); resolver.close(); port.cached(Collections.singletonMap(a,body(a)));
        check(resolver.getOrRequest(a) == null && port.loads.isEmpty(), "closed generation ignores old cache callback");
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a);
        resolver.getOrRequest(a); Map<Target, ReplyContextBody> knownEmpty = new HashMap<>(); knownEmpty.put(a,null);
        port.cached(knownEmpty); check(port.loads.isEmpty() && resolver.getOrRequest(a)==null, "known cache body absent produces no fake content or fallback bypass");
        port = new Port(); resolver = coordinator(port, current, foreground, changed, a);
        resolver.getOrRequest(a); port.cached(Collections.emptyMap());
        ReplyContextBody direct = new ReplyContextBody(a, "<p>直接父楼真实正文</p>" + head("999"), Collections.emptyList(), "回复原文");
        port.loaded(0,direct); resolver.getOrRequest(a);
        check(port.loads.equals(Arrays.asList(a)), "parent's own reply header is not recursively requested");
        foreground[0] = false; port = new Port(); resolver = coordinator(port, current, foreground, changed, a);
        resolver.getOrRequest(a); check(port.cacheReads==0 && port.loads.isEmpty(), "offscreen binds initiate neither cache nor network");
    }
    public static void main(String[] args) {
        headers(); document(); policies();
        System.out.println("PASS: " + assertions + " direct-parent recovery assertions (synthetic fixtures)");
    }
}
