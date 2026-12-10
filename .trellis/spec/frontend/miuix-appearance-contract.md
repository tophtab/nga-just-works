# Miuix appearance and adaptive home contract

## Profile publication cost and transient operation feedback

- Publish profile action/avatar state only when its immutable profile snapshot or
  active/started host keys change. Keep synchronous account and action-lease
  revocation in the existing lifecycle/account owner; unrelated composition and
  scrolling must not re-read those business owners. The resolved Compose runtime
  supports keyed `SideEffect`; use the official synchronous API, not an extra
  coroutine or custom last-snapshot owner.
- This profile flow has an explicit user-requested Toast exception to the usual
  Snackbar preference. Route transient operation messages directly from valid
  action/editor callbacks through the existing `ToastUtils` Miuix override.
  Ignore null/blank clear events. Do not store these messages in Compose state,
  replay them on reentry, or insert feedback cards that change list geometry.
- Runtime publication counts are workload evidence, not measured Android frame
  rates. Preserve full signature HTML, late image height changes, its document
  and navigation fences, and all existing appearance effects unless a measured
  owner-specific regression warrants a separate change.

## Scope and isolation

Use this contract for Miuix dependency upgrades, launcher icons, title label
backgrounds, signatures, home navigation and appearance-specific settings.
Classic and Miuix are runtime appearances of the same application. A dependency
upgrade affects both; a runtime style gate is not proof of classic compatibility.

- Keep classic launcher assets, home category ordering, TabRow/Pager behaviour,
  title formatting and signature HTML semantics unchanged.
- Miuix has fixed destinations and one `key_miuix_bottom_bar_style` string.
  Read only the style from the retired `key_miuix_home_nav` JSON when needed;
  old order/hidden fields and the classic `key_home_board_order` are not inputs.
- Hide the style preference outside Miuix. The retired category editor remains
  an inert upgrade-compatible Fragment, with no repository or edit controls.
- Reuse the existing category source and `ForumBoardContent`; do not mutate
  `boardLiveData` to implement an appearance-specific projection.

## Dependency and build gate

The migrated public modules are `miuix-ui`, `miuix-preference`, `miuix-icons`
and the optional OS4 surface implementation `miuix-glass`, all at
0.9.5-rc01. The monolithic 0.8.8 artifact is retired. Verify exact-version official
source before using APIs; older skill examples do not establish rc signatures.
The verified toolchain is AGP9.5.2, Gradle9.6, Kotlin2.4.21, JDK17 and compile SDK
37.2. Install min SDK29, target SDK36 and JVM17 remain unchanged.

Built-in Kotlin plus `com.android.legacy-kapt` retain the existing processor
owners. ButterKnife/Java switch callers require the documented final-R
compatibility settings until a separate migration retires them. Do not silently
suppress deprecated/unsupported project options.

Run all JVM tests, lint, Debug/AndroidTest and R8 optimization after upgrading.
R8 verification may use a standard debug keystore in a process-local environment;
it must not fetch production signing material or assemble/publish a Release.
An optional SARIF writer failure must not disable lint detectors: retain and
inspect every XML report for Error/Fatal, plus HTML output.

## Launcher and lifecycle

- The real MainActivity stays enabled. Stable ClassicLauncher/MiuixLauncher
  aliases select old/new icons; preserve their component names in future builds.
- API33+ switches both aliases atomically; earlier versions enable the new alias
  before disabling the old. Re-read effective PackageManager component state and
  verify exactly one launcher. Manifest `ActivityInfo.enabled` is not effective
  runtime state for a default-disabled alias.
- Restart Main via a copy of its intent with the real target class, never a
  potentially disabled alias. Keep data/extras and the existing task mode.
- Include aliases in home-to-topic Activity Embedding matching. WSA does not
  prove OEM split behaviour, even when launcher tests pass.

## Fixed home destinations and styles

The only top-level stable IDs are `bookmark`, `all` and `profile`. The first
keeps the existing favourites; All embeds the original five non-bookmark category
tabs and grids; Profile embeds the account-owned legacy profile information and
all self-eligible legacy operations, including the existing More-menu routes.
The profile identity card owns account switching and login. Do not add a trailing
Full Profile shortcut in place of missing embedded functionality.
The outer native Pager owns horizontal swipes between all three destinations;
the inner All category Pager has user scrolling disabled while category labels
remain click-selectable. Bookmark drag reorder temporarily locks outer navigation.
Map category IDs back to source indices and guard old lazy callbacks during source
loading without re-keying the entire home composition.

The only appearance preference is Bottom Bar Style: `classic`, `floating`,
`os4`. Use official NavigationBar, FloatingNavigationBar or GlassNavigationBar,
respectively. Every bar and rail uses the same outline/filled vector pair for
unselected/selected destinations; changing only tint is insufficient.

Glass's transitive blur artifact declares API33, but the official integration
permits the precisely scoped manifest override. Keep the app at min29. Enter
the separate RequiresApi33 OS4 owner only on API33+; older devices keep the
saved OS4 preference but render the basic floating bar, without recording blur.
Do not add blur types to baseline home signatures. Record opaque page content,
not the Glass bar itself. Apply a 24dp horizontal outside gutter to the official
Glass capsule, retaining the component's own system insets and item padding. Do
not apply the gutter to the recorded page viewport or other navigation styles.
The OS4 recorded viewport must extend underneath the capsule; place bottom avoidance in each grid/profile list's contentPadding so
the last item can still scroll above it. Normal/floating/classic padding remains.

Wide tablet panes use a three-item rail and a full-window top bar. The app title
stays start-aligned in the native leading slot on both compact and rail layouts;
the bar and rail no longer own an avatar, name, or account-popup placeholder.
Place an accessible switch-account icon at the far end of the self-profile
avatar/name/UID BasicComponent. Its anchored native popup retains saved-account
selection and one trailing Login item, including when no account is logged in.
Retire popup state on profile deactivation, host stop, account replacement, or
selection change. Retained callbacks re-check the live account snapshot and host
lifecycle before selecting an index or opening Login. Other-user profiles never
expose this control. Do not duplicate Login in the global overflow or profile
empty-state actions. Keep previous My Topics/Replies/Cache/Messages/
Favourites/Settings routes in More. Notification remains between Search and More.
Classic menus, ordering and notification placement remain untouched.

Miuix favourites and every All category must pass through the content-only
adaptive HomePage. Compact requires tablet identity from maximum metrics,
full-window eligibility and an independently usable parent width of at least
600dp; eligible content is capped at 480dp and centred. Do not compact a narrow
split pane or derive device identity from the rail-reduced width.

Profile uses the existing ProfileData/JsonProfileLoadTask wire chain in explicit
quiet mode. The old constructor remains non-quiet for classic. Visible-tab and
Lifecycle START govern request activity; stop/dispose/owner changes cancel and
invalidate generations. Verify response UID and session before publishing. Do
not display raw server flag JSON or infer a mute from an arbitrary profile flag.
Snapshot every legacy profile field, admin-forum row and reputation row without
aliasing mutable DTO lists. Render the entire BBCode signature through the existing
decoder/frame and preserve links. Use the existing signature/avatar editors and
check their actual result payloads. Profile information retains the original
paired, multi-field row density using
equal-width columns inside Miuix cards, with complete values wrapping naturally.
Self-eligible profile operations render as direct, paired buttons inside the
profile content, never as entries injected into the Shell More menu. The Shell
retains global tools and suppresses duplicated profile topic/reply routes while
the profile destination is active. Profile entries are available only while the
destination is settled and active. Every retained click
and editor result must recheck its account/session/generation lease; page exit,
stop, logout or account changes revoke old closures. Classic ProfileActivity and
its protocols remain independently available and unchanged.

Do not bind profile activity to generic Pager `isScrollInProgress`: a vertical
child fling can open a zero-horizontal-offset parent scroll session. Use the real
horizontal drag interaction, current/settled page identity, pending navigation and
page offset instead. Keep rows and signature mounted during zero-motion busy
sessions; actual departure and lifecycle stop still revoke actions. The Miuix
avatar menu contains only account switching and login, not a duplicate profile
launcher.

For profile AI analysis on Miuix hosts, keep `SummaryController` as the sole
request/copy-text owner and render one official bottom-floating `WindowDialog`.
Only the body scrolls; close/retry/copy remain outside it within actual window
constraints. Thinking is separate from the copyable answer. Close first revokes
presentation updates, then cancels the controller; remove the attached Compose
host and clear transient content after the official dismiss finishes, or promptly
on Activity stop/destroy. Classic and floor-summary presentations keep their
existing AlertDialog and resource contract.

## Chrome, notifications and appearance exit

Use one semantic surface for Scaffold, body recording and OS4; the `background`
role can be white while `surface` is grey and must not cover it. API33 Miuix
top-bar backgrounds sample only the opaque body with the official backdrop blur.
The foreground title/actions are siblings and never enter the recording or blur.
Native reader hosts are the explicit exception: `MiuixReaderShell` passes
`captureContentForBlur=false`, so backdrop recording captures only the opaque
theme surface, not a second draw of the native body. The toolbar therefore uses
uniform page colour rather than live article imagery. This local visual downgrade
prevents the reproduced native WebView replay white flash; normal Compose pages
and home OS4 retain dynamic body sampling. Viewport clipping separately fixes
out-of-bounds drawing and must not be described as this white-flash root cause.
API29–32 retain an opaque surface; classic is unchanged. Grid/profile viewports
extend beneath both floating and OS4 bottom capsules. Their bottom clearance
belongs to list contentPadding, never a shrunken page viewport exposing a full-width
Scaffold surface behind the capsule. The regular bottom bar remains space-occupying;
the persistent rail suppresses bottom overlays. An unsupported OS4 runtime falling
back to floating uses the same overlay contract without adding blur API types.
Grid/profile viewports
extend behind the top bar, with header avoidance in contentPadding. All's fixed
category header is measured by the shared overlay's SubcomposeLayout before its
pages compose, never using a zero-height first frame or post-layout state write.
The single-account hint is a full-width grid item in Miuix; dragging must subtract
that item's offset before indexing bookmarks. Classic keeps its previous hint.

Night Mode and Follow System are adjacent actual preferences. The dynamic bar
style option is immediately after Appearance, with distinct orders rather than
equal-order title sorting. Scroll-hide actions live only in Laboratory under the
existing key, preserving values. Miuix home More ends with Settings then About;
classic keeps its established settings route. Test the real PreferenceGroup/menu.

Home's More explicitly enables `fitAllItems`; all other action/context menus
keep the official scrolling default. rc01 ListPopupColumn's eight-item height
policy cannot show the complete ten-action home menu. Use the existing official
popup host and DropdownImpl rows with HomeOverflowLayout measuring every row
without installing scroll semantics. Prefer one column; if height is insufficient
and width permits, balance two columns without dropping/reordering actions.
Respect safe drawing/IME bounds and actual text/font-scaled row heights, with
at least 44dp targets. Validate a real narrow task window, not a shrunken decor
inside a larger task; use raw Compose geometry and actual coordinate taps so
cached accessibility reveal transforms cannot hide clipped rows. Extremely small
windows remain a physical fit boundary, never falsely report them as all-visible.

Only one stable selected destination is saveable. A normal remembered PagerState
starts at that destination with zero offset, not an independently restored mid-page
offset. Set the target on click; allocate a request ticket before cancelling old
navigation, and only the latest ticket may clear pending. Observe the
current-page/pending pair after both click and native swipe. A real
DragInteraction.Start, not isScrollInProgress, invalidates the old click ticket
before cancelling its job; no reverse selection-to-scroll feedback loop is added.
Profile requests require
no pending navigation, the selected/settled profile page and zero offset. Keep all
three lightweight page bodies and same-owner successful profile state mounted;
inactive cancels requests, true background stop/logout/credential change clears.

The notification icon uses the regular Miuix outline style and an account-owned
count, not global reply_count. Use a 48dp layout and verify its effective hit area
is at least 44dp. A red/white top-right badge is hidden at zero and caps visual
digits to 99+, with the real number in one accessible description. Bad/expired
responses are errors, not authoritative zero; legacy classic decoding is retained.

An appearance change is a normal animated exit, not a process kill/restart. Freeze
the old rendered appearance and block re-entrant recreation while its originating
task exits. Validate task-root package before AppTask removal, leave other tasks
alone, await the captured old Activity destructions, then apply style and reconcile
launcher aliases. Timeout restores input/geometry and keeps the old alias. New
surviving windows need explicit style reconciliation. Alias failure stays pending
with bounded, predicate-checked retries; do not treat a main-thread post as a task
destruction barrier. Reconcile derived WebView and embedding colours on commit.

## Signature and title labels

Miuix signatures have a theme-coloured 1px border, 12px radius and 8px padding.
Classic keeps its previous 3px border/4px padding and decoded HTML exactly. Do
not rewrite signature content or remove links/images to change the frame.

A top-level Miuix topic title includes the formatted subject and appended
`[sub-board]`. Every complete non-nested `[]` pair gets its own grey rounded
underlay. Preserve brackets, UTF-16 indices, Spanned/AnnotatedString styles,
search highlight, click semantics and normal wrapping. Reply content is excluded.
Draw per visible line and clip at visible ellipsis bounds; do not replace words
with non-wrapping spans or split one title into independently measured Texts.

## Verification

`MiuixHomeNavigationTest`, label geometry/range tests and signature tests cover
pure rules. `MiuixUpgradeInstrumentedTest` exercises the real Home Composable's
empty/load/clear and pane transitions, PackageManager alias reversibility, the
subject plus sub-board tag ranges, and actual WebView computed signature styles.
They complement, not replace, classic/Miuix phone/tablet UI playback.
`MiuixThreeTabsInstrumentedTest` checks real outline/filled vectors and measures
the title against the full application window. Profile controller/session/task
and compact policy tests cover account/late-response and width boundaries. API
gate tests are not old-platform execution; WSA extension0 is not an OEM split
transition test.
