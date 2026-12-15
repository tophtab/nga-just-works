import java.util.*;
import java.io.File;
import sp.phone.http.bean.*;
import sp.phone.mvp.model.entity.ThreadPageInfo;
import sp.phone.mvp.model.thread.*;
import sp.phone.mvp.model.convert.ReplyContextRenderer;
import sp.phone.param.ArticleListParam;
import sp.phone.replycontext.*;
import sp.phone.replycontext.ReplyHeaderReference.Target;
import sp.phone.theme.ThemeManager;

/** Real DTOs/body decoders; cache storage and Android preferences are private synthetic I/O edges. */
public final class ReplyContextBoundaryTest {
    private static int checks;
    private static final int TID = 48095149;
    static void check(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    static ThreadRowInfo row(int pid, int floor, String content) {
        ThreadRowInfo row = new ThreadRowInfo(); row.setTid(TID); row.setPid(pid); row.setLou(floor);
        row.setContent(content); row.setAuthorid(7); row.setFormattedHtmlData("unchanged-parent-document");
        row.getImageUrls().add("unchanged-parent-index"); return row;
    }
    static ThreadData page(ThreadRowInfo... rows) {
        ThreadData page = new ThreadData(); page.setRowList(Arrays.asList(rows));
        ThreadPageInfo info = new ThreadPageInfo(); info.setTid(TID); page.setThreadInfo(info);
        page.setPagingInfo(new ArticlePagingInfo(TID, ArticleSource.READ_PHP, 20));
        page.setRawData("{\"data\":{\"__GLOBAL\":{\"_ATTACH_BASE_VIEW\":\"http://img9.nga.cn/attachments\"}}}");
        return page;
    }
    static void render() {
        String source = "[b]父楼正文[/b]<br/>[url=https://example.org/direct?pid=1010&tid=" + TID
                + "]原链接[/url]<br/>[img]./a.png[/img]<br/>[quote]父楼已有引用[/quote]";
        ThreadRowInfo parent = row(1010,10,source); ThreadData page=page(parent); Target target=new Target(TID,1010,1);
        check(ReplyContextRenderer.find(page,target)==parent, "exact positive PID source is selected");
        check(ReplyContextRenderer.find(page,new Target(TID,999,1))==null, "no floor-number fallback for a different PID");
        check(ReplyContextRenderer.find(page,new Target(TID+1,1010,1))==null, "exact TID mismatch is rejected");
        check(ReplyContextRenderer.find(page(parent,parent),target)==null, "duplicate PID is ambiguous, not first-row guessing");
        check(ReplyContextRenderer.hasExactRow(page(parent,parent),target), "known ambiguous original is final, not bypassed");
        ThreadData wrong = page(parent); wrong.setPagingInfo(new ArticlePagingInfo(TID+1,ArticleSource.READ_PHP,20));
        check(ReplyContextRenderer.find(wrong,target)==null, "response scope mismatch is rejected even if a row PID matches");
        for (boolean miuix : new boolean[]{false,true}) {
            ThemeManager.miuix = miuix;
            ReplyContextBody body = ReplyContextRenderer.render(page,parent,target);
            check(body!=null, "actual parent body renders in classic and Miuix");
            String display = body.attachTo("<html><body><div class='quote'><b>原回复头</b></div><p>第29楼自己的正文</p></body></html>");
            check(display.contains("父楼正文") && display.contains("父楼已有引用") && display.contains("第29楼自己的正文"), "real decoder keeps direct source, its existing quotes, and child prose");
            check(display.contains("https://example.org/direct?pid=1010&tid="+TID), "real parent link is not reconstructed");
            String card = display.substring(display.indexOf("class='quote") - "<div ".length(), display.indexOf("第29楼自己的正文"));
            check(card.startsWith("<div class='quote") && card.contains("<div class='reply-context-body'")
                    && card.split("class='quote", -1).length == 3,
                    "parent source stays inside the existing card without adding a second background; original nested quote remains");
            for (String destination : new String[]{"[pid=1010," + TID + ",1]Reply[/pid]", "[tid=" + TID + "]Topic[/tid]"}) {
                String reply = "[b]Reply to " + destination + " Post by [uid=7]甲[/uid] (2026-12-14 10:00)[/b]<br/>我的回复";
                gov.anzong.androidnga.core.data.HtmlData data = new gov.anzong.androidnga.core.data.HtmlData(reply);
                data.setMiuixStyle(miuix);
                data.setNGAHost("https://bbs.nga.cn/");
                String header = gov.anzong.androidnga.core.decode.ForumDecoder.decode(reply, data, new ArrayList<>());
                String combined = body.attachTo("<body>" + header + "</body>");
                check(combined.indexOf("甲") >= 0 && combined.indexOf("甲") < combined.indexOf("父楼正文")
                        && combined.indexOf("父楼正文") < combined.indexOf("我的回复"), "decoded byline before parent and child");
                check(combined.indexOf("class='reply-context-body'") > combined.indexOf("class='quote")
                        && !combined.contains("回复原文"), "one clean merged card, no verbose attribution label");
                check(combined.indexOf("父楼正文") < combined.indexOf("我的回复"), "source body stays above the child response");
                check(combined.equals(body.attachTo(combined)), "rebinding keeps the rendered reply unchanged");
            }
            check(body.imageUrls(Collections.emptyList()).contains("http://img9.nga.cn/attachments/a.png"), "parent's own page attachment prefix drives actual image decoding");
        }
        check(source.equals(parent.getContent()) && parent.getFormattedHtmlData().equals("unchanged-parent-document")
                && parent.getImageUrls().equals(Arrays.asList("unchanged-parent-index")), "render never mutates source/document/image model");
        parent.isInBlackList=true; check(ReplyContextRenderer.render(page,parent,target)==null, "blocked source is not displayed");
        parent.isInBlackList=false; parent.setContent(null); check(ReplyContextRenderer.render(page,parent,target)==null, "absent source does not generate context");
        parent.setContent(source); parent.setPresentation(new ArticleRowPresentation(false,true));
        check(ReplyContextRenderer.render(page,parent,target)==null, "unavailable source metadata cannot be bypassed");
        parent.setPresentation(null);
        parent.setTid(0);
        check(ReplyContextRenderer.find(page,target)==parent,
                "a missing row TID may use only its explicit matching response TID without model mutation");
        check(ReplyContextRenderer.render(page,parent,target)!=null && parent.getTid()==0,
                "response-scoped TID rendering does not rewrite the original row identity");
        parent.setTid(TID);
        ThreadRowInfo root=row(0,0,"实际主楼"); check(ReplyContextRenderer.find(page(root),new Target(TID,0,1))==root, "only real floor-zero PID-zero root is eligible");
        root.setLou(29); check(ReplyContextRenderer.find(page(root),new Target(TID,0,1))==null, "PID zero cannot stand for arbitrary reply floor");
    }
    static void caches() {
        ArticleListParam request = new ArticleListParam(); request.tid=TID; request.page=2;
        ThreadData original = page(row(2029,29,"自己的正文"));
        Target target=new Target(TID,1010,2); Set<Target> targets=new LinkedHashSet<>(Arrays.asList(target));
        ArticleCacheStore.reset();
        ArticleCacheStore.put("42",TID,"read_php-20",2,page(row(1010,10,"已缓存直接父楼")));
        ArticleCacheStore.put("43",TID,"read_php-20",2,page(row(1010,10,"另一个账号正文")));
        Map<Target,ReplyContextBody> hit=ReplyContextCachedPages.load(new File("."),original,request,"42",targets,()->true);
        check(hit.get(target)!=null && hit.get(target).attachTo("<body>自己的正文</body>").contains("已缓存直接父楼"), "exact owned cache hit supplies the direct parent");
        check(ArticleCacheStore.reads.size()==1 && ArticleCacheStore.reads.get(0).equals("42/"+TID+"/read_php-20/2"), "only current owner/exact TID/layout/header hint is read");
        ArticleCacheStore.reset();
        for (int p=1;p<=12;p++) ArticleCacheStore.put("42",TID,"read_php-20",p,page(row(5000+p,p,"不匹配的楼")));
        Map<Target,ReplyContextBody> miss=ReplyContextCachedPages.load(new File("."),original,request,"42",targets,()->true);
        check(miss.isEmpty() && ArticleCacheStore.reads.size()==4, "cache miss reads at most four pages, never a whole-thread scan");
        ArticleCacheStore.reset(); request.loadCache=true; request.cacheOwner=null; request.cacheLayoutId=null;
        check(ReplyContextCachedPages.load(new File("."),original,request,"42",targets,()->true).isEmpty() && ArticleCacheStore.pageCalls==0,
                "unowned legacy archive cannot provide an automatic cross-page parent");
        request.cacheOwner="43"; request.cacheLayoutId="read_php-20";
        check(ReplyContextCachedPages.load(new File("."),original,request,"42",targets,()->true).isEmpty() && ArticleCacheStore.pageCalls==0,
                "wrong cache owner is rejected before any I/O");
        request.loadCache=false;
        check(ReplyContextCachedPages.load(new File("."),original,request,"42",targets,()->false).isEmpty() && ArticleCacheStore.pageCalls==0,
                "stale account callback is rejected before cache access");
        original.setPagingInfo(new ArticlePagingInfo(TID,ArticleSource.APP_API,null));
        check(ReplyContextCachedPages.load(new File("."),original,request,"42",targets,()->true).isEmpty() && ArticleCacheStore.pageCalls==0,
                "unknown cache layout does not trigger broad account/thread enumeration");
    }
    public static void main(String[] args) { render(); caches(); System.out.println("PASS: "+checks+" real DTO/decoder and isolated cache assertions"); }
}
