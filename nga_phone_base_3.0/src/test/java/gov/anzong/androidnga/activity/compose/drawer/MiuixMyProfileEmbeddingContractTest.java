package gov.anzong.androidnga.activity.compose.drawer;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Source-wiring guards only; these do not claim WebView/menu/device execution. */
public class MiuixMyProfileEmbeddingContractTest {
    private static final Path ROOT = root();
    private static final Path MAIN = ROOT.resolve("nga_phone_base_3.0/src/main");
    private static final Path DRAWER = MAIN.resolve("java/gov/anzong/androidnga/activity/compose/drawer");

    @Test public void embeddedSignatureUsesExistingBbcodeDecoderAndSignatureWrapperWithoutSixLineCap() throws Exception {
        String all = embeddedSources();
        assertTrue("Render full decoded BBCode, not raw summary Text", all.contains("ForumDecoder.decode("));
        assertTrue("Reuse established Miuix signature HTML semantics", all.contains("MiuixSignatureHtml.wrap("));
        assertFalse("Nine-line signatures must remain fully reachable in the embedded page",
                Pattern.compile("maxLines\\s*=\\s*6\\b").matcher(all).find());
        assertFalse("Do not route to the old full page as a substitute", all.contains("ARouterConstants.ACTIVITY_PROFILE"));
        assertFalse(all.contains("ProfileActivity::class"));
    }

    @Test public void profileRendersDirectActionsWithoutAShellPublicationOrSecondToolbar() throws Exception {
        String screen = text(DRAWER.resolve("MiuixMyProfileScreen.kt"));
        assertFalse("The profile owns its direct actions, not a Shell menu bridge", screen.contains("onActionsChanged"));
        assertTrue(screen.contains("MiuixMyProfileActionGrid(inlineEntries)"));
        assertTrue(screen.contains("onEntriesChanged = { inlineEntries = it }"));
        assertFalse("Do not replace direct buttons with a page-local More popup", screen.contains("MiuixIcons.More"));
        assertFalse(screen.contains("TopAppBar("));
    }

    @Test public void emptyAdminSectionIsOmittedInBothEmbeddedTargetsAndClassicProfile() throws Exception {
        for (String file : Arrays.asList("MiuixMyProfileScreen.kt", "MiuixOtherProfileView.kt")) {
            String source = text(DRAWER.resolve(file)).replaceAll("\\s+", "");
            assertTrue(file + " must not render a management card with no forums",
                    source.contains("if(details.adminForums.isNotEmpty()){item(key=\"admin-forums\")"));
        }
        String classicScreen = text(MAIN.resolve("java/gov/anzong/androidnga/ui/profile/ClassicProfileScreen.kt"))
                .replaceAll("\\s+", "");
        assertTrue("Classic Compose profile omits the empty admin card for both null and empty data",
                classicScreen.contains("valadminForums=profile.adminForums.orEmpty()")
                        && classicScreen.contains("if(adminForums.isNotEmpty()){item(key=\"admin-forums\")"));
        String classic = text(MAIN.resolve("java/gov/anzong/androidnga/activity/ProfileActivity.kt"));
        assertTrue("Preserve existing self/other menu qualification coverage", classic.contains("val self = isCurrentProfile()"));
    }

    @Test public void allActualLegacyMenuEntriesAndSelfOtherQualificationAreAccountedFor() throws Exception {
        assertEquals(Arrays.asList("menu_ai_summary", "menu_send_message", "menu_ban_this_one", "menu_search_post",
                "menu_search_reply", "menu_modify_avatar"), menuIds("menu_user_profile.xml"));
        assertEquals(Arrays.asList("menu_share", "menu_open_by_browser", "menu_copy_url"), menuIds("menu_default.xml"));
        String legacy = text(MAIN.resolve("java/gov/anzong/androidnga/activity/ProfileActivity.kt"));
        assertTrue(legacy.contains("val self = isCurrentProfile()"));
        assertTrue(legacy.contains("hasCurrentProfile() && BlacklistPolicy.isSelf("));
        assertTrue(legacy.contains("canSendMessage = loaded && !self"));
        assertTrue(legacy.contains("canModifyAvatar = self"));
        assertTrue(legacy.contains("um.checkBlackList(profile.uid)"));
        assertTrue(legacy.contains("val visible = BlacklistPolicy.canToggle(profile.uid, um.userId, ban)"));
        assertTrue(legacy.contains("canToggleBlacklist = banVisible"));
        assertTrue(legacy.contains("mBlacklistTarget = profile.uid"));
        assertTrue(legacy.contains("mBlacklistWasBlocked = ban"));
        assertTrue(legacy.contains("um.checkBlackList(uid) != mBlacklistWasBlocked"));
        String defaults = text(MAIN.resolve("res/menu/menu_default.xml"));
        assertFalse("Refresh is a new embedded recovery/action, not an inherited legacy menu", defaults.contains("menu_refresh"));
        assertTrue(defaults.contains("android:visible=\"false\""));
        String base = text(MAIN.resolve("java/gov/anzong/androidnga/activity/BaseActivity.java"));
        assertTrue(base.contains("case android.R.id.home:"));
        assertFalse(base.contains("case R.id.menu_refresh:"));
    }

    @Test public void actionSelectionAndIndependentLeaseHaveClickAndEditorResultFences() throws Exception {
        Path path = DRAWER.resolve("MiuixMyProfileActionFence.kt");
        assertTrue("Embedded actions need an independently revocable click lease", Files.isRegularFile(path));
        String fence = text(path);
        assertTrue(fence.contains("fun current(lease:"));
        assertTrue(fence.contains("sameSession(readOwner())"));
        assertTrue(fence.contains("ownerKey ==="));
        assertTrue(fence.contains("fun acceptsResult("));
        assertTrue(fence.contains("fun selection("));
        assertTrue(fence.contains("SIGNATURE"));
        assertFalse("The self destination must never offer another-user messages", fence.contains("SEND_MESSAGE"));
        assertFalse("The legacy share entry stays hidden", fence.contains("SHARE"));
    }

    @Test public void editorsAndRichViewHaveExplicitOwnerBoundReturnAndDisposalWiring() throws Exception {
        String screen = text(DRAWER.resolve("MiuixMyProfileScreen.kt"));
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        assertTrue(screen.contains("rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult())"));
        assertTrue(screen.contains("fence.acceptsResult(ticket, result.resultCode"));
        assertTrue(screen.contains("getStringExtra(\"sign\")"));
        assertFalse("Avatar Flow does not return an ActivityResult", screen.contains("getStringExtra(\"avatar\")"));
        String actions = text(DRAWER.resolve("MiuixMyProfileActions.kt"));
        assertTrue(actions.contains("AvatarChangeFlow.start(hostActivity)"));
        assertTrue(actions.contains("fence.acceptsAvatarCompletion(ticket)"));
        assertTrue(screen.contains("session.refreshAfterEdit()"));
        assertTrue(rich.contains("onRelease = { it.release() }"));
        assertTrue(rich.contains("stopLoading()"));
        assertTrue(rich.contains("destroy()"));
        assertTrue("Detach launchers and weak Activity even if an old menu closure is retained", screen.contains("actions.dispose()"));
    }

    @Test public void emptySignaturePlaceholderBelongsOnlyToRenderingNotEditorInput() throws Exception {
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        assertTrue(rich.contains("val displaySignature = signature.takeIf { it.isNotBlank() && it != \"N/A\" } ?: \"无签名\""));
        assertTrue(rich.contains("ForumDecoder.decode(displaySignature, HtmlData.create(displaySignature,"));
        String adapter = text(DRAWER.resolve("MiuixMyProfileTaskLoader.kt"));
        assertTrue(adapter.contains("signature = data.sign.orEmpty()"));
        String actions = text(DRAWER.resolve("MiuixMyProfileActions.kt"));
        assertTrue(actions.contains("putExtra(\"prefix\", details.signature)"));
    }

    @Test public void imageRelayoutDoesNotAllocateOrReplaceTheHeightCallbackInsideDraw() throws Exception {
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        String draw = rich.substring(rich.indexOf("override fun onDraw("), rich.indexOf("fun release()"));
        assertFalse("The document must reuse its height callback", draw.contains("Runnable {"));
        assertFalse("Do not rescan the main queue for every height change", draw.contains("removeCallbacks"));
    }

    @Test public void eachHtmlDocumentOwnsItsViewHeightStateAndReleaseScope() throws Exception {
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        int documentKey = rich.indexOf("key(html) {");
        int heightState = rich.indexOf("var contentHeight by remember { mutableIntStateOf(1) }");
        int view = rich.indexOf("AndroidView(");
        assertTrue("A new HTML document must dispose the old native View, not reuse its DOM with a new action lease", documentKey >= 0);
        assertTrue("Height state must also belong to the keyed document, not survive it", documentKey < heightState && heightState < view);
        String scope = rich.substring(documentKey, rich.indexOf("private fun Int.profileHex()"));
        assertTrue(scope.contains("factory = { context -> MiuixMyProfileSignatureView(context) }"));
        assertTrue(scope.contains("onRelease = { it.release() }"));
        String release = rich.substring(rich.indexOf("fun release()"));
        assertTrue(release.contains("pendingHeight.cancel()"));
        assertTrue(release.contains("removeCallbacks(pendingHeight)"));
        assertTrue(rich.contains("if (released || !canNavigate()) true"));
    }

    @Test public void cachedSignatureStaysMountedWhileOnlyItsNavigationLeaseIsRetired() throws Exception {
        String screen = text(DRAWER.resolve("MiuixMyProfileScreen.kt"));
        assertTrue("Account/session changes still replace the complete content owner", screen.contains("key(state.ownerKey) {"));
        assertTrue("Visibility/STOP changes the lease, not presence of the HTML document",
                screen.contains("val lease = if (active && started.value) fence.capture() else null"));
        assertFalse("Do not wrap the native document in a visibility-removal branch",
                screen.contains("if (active && started.value) {"));
        assertTrue(screen.contains("active && started.value && lease != null &&"));
        assertTrue(screen.contains("fence.current(lease)?.takeUnless { it.loading } != null"));
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        int update = rich.indexOf("update = { view ->");
        int lease = rich.indexOf("view.canNavigate = canNavigate", update);
        int show = rich.indexOf("view.show(html)", update);
        assertTrue("A kept WebView receives the new lease before unchanged-HTML short-circuiting", update < lease && lease < show);
        assertTrue(rich.contains("if (released || html == value) return"));
    }

    private static List<String> menuIds(String name) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        NodeList nodes = factory.newDocumentBuilder().parse(MAIN.resolve("res/menu/" + name).toFile()).getElementsByTagName("item");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            String value = ((Element) nodes.item(i)).getAttributeNS("http://schemas.android.com/apk/res/android", "id");
            ids.add(value.substring(value.indexOf('/') + 1));
        }
        return ids;
    }

    private static String embeddedSources() throws Exception {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> paths = Files.list(DRAWER)) {
            for (Path path : (Iterable<Path>) paths.filter(p -> p.getFileName().toString().startsWith("MiuixMyProfile")
                    && p.toString().endsWith(".kt"))::iterator) all.append(text(path)).append('\n');
        }
        return all.toString();
    }

    private static String text(Path path) throws Exception { return Files.readString(path, StandardCharsets.UTF_8); }
    private static Path root() {
        for (Path path = Path.of(System.getProperty("user.dir")).toAbsolutePath(); path != null; path = path.getParent()) {
            if (Files.isDirectory(path.resolve("nga_phone_base_3.0/src/main"))) return path;
        }
        throw new AssertionError("Run this test from the repository or one of its modules");
    }
}
