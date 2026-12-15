package sp.phone.view.editor;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.style.QuoteSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.widget.EditText;

import org.junit.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/** Actual PostBody -> Editable -> PostFormatSpans.apply -> production span drawing. */
public class PostFormatSpansBoundaryTest {
    private static final String HEADER = "[pid=23,99,2]Reply[/pid] [b]Post by [uid=1]甲[/uid] (2026-12-14 10:20):[/b]\n";
    private static final String REPLY = "[quote]"+HEADER+"父楼正文\n第二段[/quote]\n自己的回复🙂";
    private static EditText editor(PostBody body, boolean night) {
        Resources resources=new Resources(HostColors.day(),HostColors.night());resources.night=night;
        EditText editor=new EditText(new Context(resources));editor.setText(body.text());return editor;
    }
    private static List<Canvas.Op> ofKind(Canvas canvas,String kind) {
        List<Canvas.Op> out=new ArrayList<>();for(Canvas.Op op:canvas.ops)if(op.kind.equals(kind))out.add(op);return out;
    }
    private static long labels(Canvas canvas,String label) {
        return canvas.ops.stream().filter(op->op.kind.equals("text")&&label.equals(op.text)).count();
    }
    private static boolean fill(Canvas canvas,String kind,int color) {
        return canvas.ops.stream().anyMatch(op->op.kind.equals(kind)&&op.color==color);
    }
    private static HostEditorRenderer.Result render(EditText editor,String name)throws Exception {
        return HostEditorRenderer.render(editor,Path.of(System.getProperty("editor.render.out"),name+".png"));
    }
    private static PostBody.Mark mark(PostBody body,String kind) {
        return body.marks().stream().filter(m->m.kind.equals(kind)).findFirst().orElseThrow();
    }

    @Test public void grayQuoteAndWhiteMetadataChipsMatchReaderInBothThemes() throws Exception {
        for(boolean night:new boolean[]{false,true}){
            PostBody body=PostBody.parse(REPLY,true);EditText editor=editor(body,night);
            new PostFormatSpans(true).apply(editor,body);
            Canvas canvas=render(editor,night?"reply-dark":"reply-light").canvas;
            assertTrue("reader gray surface",fill(canvas,"path",night?0xff2d2d2d:0xfff0f0f0));
            assertTrue("reader white metadata chip",fill(canvas,"round",0xffffffff));
            assertEquals(1,labels(canvas,"发表者"));assertEquals(1,labels(canvas,"回复"));
            assertTrue(canvas.ops.stream().anyMatch(op->"发表者".equals(op.text)&&op.color==0xff000000));
            assertTrue("white chip links must stay reader blue in dark mode",canvas.ops.stream().anyMatch(op->"回复".equals(op.text)&&op.color==0xff0962d9));
            assertTrue("author link contrast",canvas.ops.stream().anyMatch(op->"甲".equals(op.text)&&op.color==(night?0xff86b8ff:0xff0962d9)));
            assertEquals(REPLY,body.source());
        }
    }

    @Test public void equalRangeNestingHasDeeperInsetAndParentIsDrawnFirst() throws Exception {
        PostBody body=PostBody.parse("[quote][quote]嵌套正文[/quote][/quote]",true);EditText editor=editor(body,false);
        new PostFormatSpans(true).apply(editor,body);List<Canvas.Op> paths=ofKind(render(editor,"equal-range-nested").canvas,"path");
        assertEquals(2,paths.size());assertEquals(0xfff0f0f0,paths.get(0).color);assertEquals(0xffe3e3e3,paths.get(1).color);
        assertTrue(paths.get(1).rect.left>paths.get(0).rect.left);
    }

    @Test public void midlineQuoteDoesNotPaintUnquotedReplyOrParentBody() throws Exception {
        PostBody body=PostBody.parse("[quote]短引用[/quote]自己的正文",true);EditText editor=editor(body,false);
        new PostFormatSpans(true).apply(editor,body);Canvas canvas=render(editor,"inline-boundary").canvas;
        List<Canvas.Op> paths=ofKind(canvas,"path");assertEquals("one explicit quote card",1,paths.size());
        Canvas.Op quote=paths.get(0);PostBody.Mark mark=mark(body,"quote");
        float end=editor.getLayout().getPrimaryHorizontal(mark.end);
        assertTrue("quote fill must stop at its source boundary",quote.rect.right<=end+11);
    }

    @Test public void ordinaryAttributionInQuoteProseIsNotMetadata() throws Exception {
        String source="[quote]正文先出现。[b]Post by [uid=1]甲[/uid] (2026-12-14 10:20):[/b]后文[/quote]";
        PostBody body=PostBody.parse(source,true);EditText editor=editor(body,false);new PostFormatSpans(true).apply(editor,body);
        Canvas canvas=render(editor,"prose-not-header").canvas;
        assertEquals(0,labels(canvas,"发表者"));assertEquals(source,body.source());
        PostBody.Mark bold=mark(body,"b");assertTrue(editor.getText().getSpans(bold.start,bold.end,StyleSpan.class).length>0);
    }

    @Test public void trailingLineBreakDoesNotShortenTheLastCardLine() throws Exception {
        PostBody body=PostBody.parse(REPLY,true);EditText editor=editor(body,false);new PostFormatSpans(true).apply(editor,body);
        List<Canvas.Op> paths=ofKind(render(editor,"full-width-last-line").canvas,"path");
        assertFalse("explicit quote must draw a card",paths.isEmpty());
        Canvas.Op last=paths.get(paths.size()-1);
        assertEquals(editor.getWidth()-editor.getCompoundPaddingLeft()-editor.getCompoundPaddingRight(),last.rect.right,.01f);
    }

    @Test public void metadataOnlyReplyHeaderHasItsOwnCardNotTheUsersBody() throws Exception {
        String source="[b]回复 [pid=23,99,2]回复[/pid] 发表者 [uid=2]乙[/uid] (2026-12-14 10:20)[/b]\n自己的回复";
        PostBody body=PostBody.parse(source,true);EditText editor=editor(body,false);new PostFormatSpans(true).apply(editor,body);
        Canvas canvas=render(editor,"metadata-only-reply").canvas;
        assertTrue(fill(canvas,"path",0xfff0f0f0));assertEquals(1,labels(canvas,"发表者"));assertEquals(1,labels(canvas,"回复"));
        assertEquals(source,body.source());
    }

    @Test public void emptyHeaderAndEmptyAuthorDoNotInstallEmptyExclusiveSpansOrExposeTags() throws Exception {
        for(String source:new String[]{"[quote][b][/b]正文[/quote]\n自己的回复", "[quote][b]Post by [uid=0][/uid] (2026-12-14 10:20):[/b]\n正文[/quote]", "[quote][/quote]自己的回复"}) {
            PostBody body=PostBody.parse(source,true);EditText editor=editor(body,true);new PostFormatSpans(true).apply(editor,body);
            assertFalse(editor.getText().toString().contains("[b]"));assertFalse(editor.getText().toString().contains("[uid"));
            render(editor,"empty-"+source.length());assertEquals(source,body.source());
        }
    }

    @Test public void targetOnlyAndEmptyHeadersUseOneReplyChipWithoutInventingMetadata() throws Exception {
        for(String source:new String[]{"[quote][pid=23,99,2]Reply[/pid] [b][/b]\n正文[/quote]",
                "[b]Reply to [pid=23,99,2]Reply[/pid][/b]\n自己的回复"}){
            PostBody body=PostBody.parse(source,true);EditText editor=editor(body,true);new PostFormatSpans(true).apply(editor,body);
            Canvas canvas=render(editor,"target-only-"+source.length()).canvas;
            assertTrue(fill(canvas,"path",0xff2d2d2d));assertEquals(1,labels(canvas,"回复"));assertEquals(0,labels(canvas,"发表者"));
            assertEquals(source,body.source());
        }
    }

    @Test public void editingHeaderBackToMetadataRetiresPreviouslyOwnedWholeBoldSpan() throws Exception {
        String source="[quote][b]Post by [uid=1]甲[/uid] (2026-12-14 10:20):[/b]\n正文[/quote]";
        PostBody body=PostBody.parse(source,true);EditText editor=editor(body,false);PostFormatSpans spans=new PostFormatSpans(true);
        spans.apply(editor,body);int start=body.text().indexOf("Post by");
        body.replace(start,7,"随口提及");editor.getText().replace(start,start+7,"随口提及");spans.apply(editor,body);
        body.replace(start,4,"Post by");editor.getText().replace(start,start+4,"Post by");spans.apply(editor,body);
        PostBody.Mark bold=mark(body,"b");
        for(StyleSpan span:editor.getText().getSpans(bold.start,bold.end,StyleSpan.class)){
            assertFalse("whole-header bold must be removed after recognition",editor.getText().getSpanStart(span)==bold.start&&editor.getText().getSpanEnd(span)==bold.end);
        }
        assertEquals(1,labels(render(editor,"edited-header").canvas,"发表者"));assertEquals(source,body.source());
    }

    @Test public void longAuthorMultilineNestedQuotesWrapWithoutFixedCardHeight() throws Exception {
        String source="[quote]"+HEADER+"[quote][pid=22,99,2]Reply[/pid] [b]Post by [uid=-1]很长的作者名称🙂很长的作者名称[/uid] (2026-12-14 10:19):[/b]\n"
                +"很长的父楼正文。".repeat(15)+"\n下一段[/quote]\n外层正文\n最后一段[/quote]\n自己的回复";
        for(boolean night:new boolean[]{false,true}){
            PostBody body=PostBody.parse(source,true);EditText editor=editor(body,night);editor.width=280;new PostFormatSpans(true).apply(editor,body);
            HostEditorRenderer.Result result=render(editor,night?"long-nested-dark":"long-nested-light");
            assertTrue(result.lines>12);assertTrue(result.height>300);assertTrue(fill(result.canvas,"path",night?0xff383838:0xffe3e3e3));
            assertEquals(2,labels(result.canvas,"发表者"));assertEquals(source,body.source());
        }
    }

    @Test public void applyingAndReapplyingDoesNotWriteTextSelectionMediaOrComposingSpans() throws Exception {
        PostBody body=PostBody.parse(REPLY,true);EditText editor=editor(body,false);int start=body.text().indexOf("自己的回复");
        editor.setSelection(body.text().length(),start);Object media=new Object(),composing=new Object();
        Editable text=editor.getText();text.setSpan(media,0,1,33);text.setSpan(composing,start,start+1,33);
        PostFormatSpans spans=new PostFormatSpans(true);spans.apply(editor,body);int count=text.getSpans(0,text.length(),Object.class).length;
        for(int n=0;n<20;n++)spans.apply(editor,body);
        assertEquals(count,text.getSpans(0,text.length(),Object.class).length);assertEquals(0,((SpannableStringBuilder)text).writes);
        assertEquals(body.text().length(),editor.getSelectionStart());assertEquals(start,editor.getSelectionEnd());
        assertEquals(0,text.getSpanStart(media));assertEquals(start,text.getSpanStart(composing));assertEquals(REPLY,body.source());
        render(editor,"selected-reply");
    }

    @Test public void classicAndOrdinaryFormattingRemainOnTheirOriginalSpanFactories() throws Exception {
        String source="[b]粗[/b][i]斜[/i][u]线[/u][del]删[/del][size=150]大[/size][color=royalblue]色[/color][url=https://x]链[/url][collapse=更多]折[/collapse][quote]经典引用[/quote]";
        for(boolean miuix:new boolean[]{false,true}){
            PostBody body=PostBody.parse(source);EditText editor=editor(body,false);new PostFormatSpans(miuix).apply(editor,body);
            assertEquals(2,editor.getText().getSpans(0,editor.getText().length(),StyleSpan.class).length);
            assertEquals(2,editor.getText().getSpans(0,editor.getText().length(),UnderlineSpan.class).length);
            assertEquals(1,editor.getText().getSpans(0,editor.getText().length(),RelativeSizeSpan.class).length);
            assertEquals(miuix?0:1,editor.getText().getSpans(0,editor.getText().length(),QuoteSpan.class).length);
            assertEquals(source,body.source());render(editor,miuix?"format-miuix":"format-classic");
        }
    }

    @Test public void nestedMarginsAreStableBeforeAndroidMeasuresTheViewAndDoNotClipLongText() throws Exception {
        String source="[quote][quote]"+"W".repeat(120)+"[/quote][/quote]";
        PostBody body=PostBody.parse(source,true);EditText editor=editor(body,false);editor.width=280;
        new PostFormatSpans(true).apply(editor,body);
        QuoteCardSpan[] cards=editor.getText().getSpans(0,editor.getText().length(),QuoteCardSpan.class);
        assertEquals("two explicit nested quote cards",2,cards.length);
        int margin=cards[1].getLeadingMargin(true);editor.width=0;
        assertEquals("layout margin must not depend on post-measure View.width",margin,cards[1].getLeadingMargin(true));
        editor.width=280;Canvas canvas=render(editor,"long-unbroken-nested").canvas;
        for(Canvas.Op text:canvas.ops)if("W".equals(text.text)){
            assertTrue("body glyph must stay inside nested card fill",canvas.ops.stream().anyMatch(op->op.kind.equals("path")&&op.color==0xffe3e3e3&&op.rect.top<=text.rect.top&&op.rect.bottom>=text.rect.bottom&&op.rect.right>=text.rect.right));
        }
    }

    @Test public void visualSourceSwitchPreservesReverseSelectionAndNeverAddsParentProse() {
        PostBody body=PostBody.parse(REPLY,true);int start=body.text().indexOf("自己的回复"),end=body.text().length();
        int sourceStart=body.toSource(start,true),sourceEnd=body.toSource(end,false);
        for(int n=0;n<10;n++){
            String source=body.source();assertEquals(REPLY,source);body=PostBody.parse(source,true);
            assertEquals(start,body.toDisplay(sourceStart));assertEquals(end,body.toDisplay(sourceEnd));
            EditText editor=editor(body,false);editor.setSelection(end,start);new PostFormatSpans(true).apply(editor,body);
            assertEquals(end,editor.getSelectionStart());assertEquals(start,editor.getSelectionEnd());
        }
    }

    @Test public void paletteRefreshUpdatesOwnedSpansWithoutWritingTheEditable() throws Exception {
        PostBody body=PostBody.parse(REPLY,true);EditText editor=editor(body,false);PostFormatSpans spans=new PostFormatSpans(true);spans.apply(editor,body);
        editor.getResources().night=true;spans.apply(editor,body);Canvas canvas=render(editor,"theme-refreshed").canvas;
        assertTrue(fill(canvas,"path",0xff2d2d2d));assertEquals(0,((SpannableStringBuilder)editor.getText()).writes);
    }
}
