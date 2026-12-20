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
        assertTrue("Render full parsed BBCode AST, not raw summary Text", all.contains("ForumAstParser.parse("));
        assertTrue("Render signature with pure Compose PostDocumentRenderer", all.contains("PostDocumentRenderer("));
        assertTrue("Use Miuix post body tokens for Miuix profile signature", all.contains("rememberMiuixPostBodyTokens("));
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
        assertFalse("Pure Compose signature must not host a legacy AndroidView/WebView", rich.contains("AndroidView("));
        assertFalse("Pure Compose signature must not depend on WebView", rich.contains("WebView"));
        assertTrue("Detach launchers and weak Activity even if an old menu closure is retained", screen.contains("actions.dispose()"));
    }

    @Test public void emptySignaturePlaceholderBelongsOnlyToRenderingNotEditorInput() throws Exception {
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        assertTrue(rich.contains("val displaySignature = signature.takeIf { it.isNotBlank() && it != \"N/A\" } ?: \"无签名\""));
        assertTrue(rich.contains("ForumAstParser.parse(displaySignature"));
        String adapter = text(DRAWER.resolve("MiuixMyProfileTaskLoader.kt"));
        assertTrue(adapter.contains("signature = data.sign.orEmpty()"));
        String actions = text(DRAWER.resolve("MiuixMyProfileActions.kt"));
        assertTrue(actions.contains("putExtra(\"prefix\", details.signature)"));
    }

    @Test public void imageRelayoutDoesNotAllocateOrReplaceTheHeightCallbackInsideDraw() throws Exception {
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        assertFalse("Pure Compose signature measures natively without onDraw height hacks", rich.contains("override fun onDraw("));
        assertFalse("Pure Compose signature does not use WebViewEx", rich.contains("WebViewEx"));
    }

    @Test public void eachHtmlDocumentOwnsItsViewHeightStateAndReleaseScope() throws Exception {
        String rich = text(DRAWER.resolve("MiuixMyProfileSignature.kt"));
        int documentKey = rich.indexOf("key(displaySignature) {");
        int renderer = rich.indexOf("PostDocumentRenderer(");
        assertTrue("Each signature document must have its own keyed composition scope", documentKey >= 0);
        assertTrue("PostDocumentRenderer must sit inside the keyed signature scope", documentKey < renderer);
        assertTrue(rich.contains("rememberProfileSignatureCallbacks(canNavigate)"));
        assertFalse(rich.contains("AndroidView("));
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
        assertTrue("Signature callbacks must stay bound to the live navigation lease",
                rich.contains("rememberProfileSignatureCallbacks(canNavigate)"));
        String classicScreen = text(MAIN.resolve("java/gov/anzong/androidnga/ui/profile/ClassicProfileScreen.kt"));
        assertTrue("Profile signature callbacks must track the latest navigation lease via rememberUpdatedState",
                classicScreen.contains("val currentCanNavigate by rememberUpdatedState(canNavigate)"));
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
