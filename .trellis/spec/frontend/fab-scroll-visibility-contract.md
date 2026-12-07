# Optional FAB scroll visibility

## State and file ownership

`key_hide_post_reply_on_scroll` defaults to `false`. The optional setting only
changes the presentation of an existing post/reply action in classic and Miuix;
icon, label, click, hold-to-refresh, pagination and permission remain unchanged.
No action callback is removed to hide a button, and settings-off must never
create a cached-reader/search action whose reply/post callback is absent.

| File / owner | Responsibility |
| --- | --- |
| `PreferenceKey`, `settings.xml`, `strings.xml`, `PhoneConfiguration` | False-default switch and live reads |
| `ScrollAwareFabBehavior` | Classic slide out/in via `translationY`, per-event 10px direction test, `setEnabled`/`reset`, and the visible-only guard that keeps a cached `GONE` action dead |
| `FabScrollController` | Miuix-only direction policy with the same per-event 10px test, owner identity, eligibility, reset/dispose; emit only visibility flips |
| `RecyclerUserScrollSource`, `FabRecyclerScrollBinding` | Miuix reader only: consumed nonzero RecyclerView Y during DRAGGING or its user-origin SETTLING; ignore layout/programmatic scroll, cancel before app-driven jumps/refresh, detach on view destruction |
| `FabScrollPreferenceBinding` | View-lifetime preference observation for either `Target` (behavior or controller); restore immediately on settings-off; clear `target` on close |
| `TopicSearchFragment` / `TopicListFragment` | Classic list lets the XML behavior receive nested pre-scroll; the Miuix page owns a controller and reset on top, refresh and reentry |
| `MiuixTopicList` / bridge / host | LazyColumn `nestedScroll.onPostScroll` reports UserInput child consumption, negative Compose Y becomes positive browsing-down; only `fabVisible` flips reach Compose state |
| `ArticleListFragment` | Creates its RecyclerView bridge only under `isMiuixHost`; the classic appearance reaches the CoordinatorLayout through RecyclerView's own nested scrolling |
| `ArticleTabFragment` | Parent owns reply visibility: classic via the XML behavior, Miuix via a controller gated by selected child identity, source View, page and reader generation; reset both `onPageSelected` and suppressed-callback `renderReaderState` selection paths |
| `MiuixReaderTabsState` / reader shell | `replyVisible` is presentation-only and drives a slide for an existing nonnull `onReply`; cached/search reader callbacks remain absent |

Classic and Miuix share one trigger, restored from the original project: a
single vertical pre-scroll event hides the button when `dy > 10` px and restores
it when `dy < -10` px. The threshold is per event and never multiplied by
density; small deltas never accumulate. Invisible (`|dy| <= 10`) events must not
change state either way. At top, page/view/generation changes, refresh and
settings-off reset. Non-user and refresh motion cannot move the button.

The classic button moves with the original `ViewCompat.animate` translation
`height + bottomMargin` and `FastOutSlowInInterpolator`; it stays `VISIBLE`, so
Material's `userSetVisibility` and any permission/availability decision survive.
The Miuix button uses the equivalent `AnimatedVisibility` slide in
`MiuixSlidingFabVisibility` (`fullHeight + 16dp`, 300ms, `FastOutSlowInEasing`);
`fabVisible`/`replyVisible` never remove the composable from the tree. Only the
two active layouts (`fragment_topic_list_board`, `fragment_article_tab`) may
mount the behavior. Pages that inflate `fragment_topic_list` (search, favorites,
我的缓存) have no `fab_post`; their `TopicSearchFragment` must skip classic
behavior resolution rather than dereference a missing button.

## Behavioral test owner and actual evidence

`FabScrollControllerTest` is the primary JVM owner for default-off behavior,
per-event 10px direction threshold, non-accumulation, top/page/settings reset,
unavailable action protection, stale owner rejection, one callback per
visibility flip, non-finite deltas, disposal and user-origin RecyclerView fling
provenance.

The behavioral tests are checked into the repository, so their policy and
Android gesture assertions can run without private runner scripts or cached
compiler outputs. A threshold, animation or owner change must fail them before it
passes them: record the failing assertion, not just the green run. Local
RED/GREEN snapshots and one-off type-check logs are not part of the source
distribution. Before committing, run the full serialized Gradle gate and the
relevant device tests rather than treating those private checks as a substitute.

Manual source review checks the adapter/Compose forwarding and teardown rather
than pinning source spelling in brittle tests.

## Remaining Android acceptance

`FabScrollInstrumentedTest` drives the real surfaces: a `CoordinatorLayout` whose
RecyclerView and behavior-equipped Material FAB mirror production, plus the real
Miuix page. It asserts the slide offset, `VISIBLE`/`userSetVisibility` retention,
settings-off restoration, the cached `GONE` guard and the Miuix post button's
slide.

The parent must also run its serialized Debug compile gate and explicitly
requested manual device checks. Exercise both appearances and both post/reply
actions: default off; down/up below/above 10px; user fling vs programmatic jump;
pull-refresh, rebound, anchor restoration; top, pager swipe and reader-state
jump; toggling off while hidden; cached/no-action pages; repeated view recreation
and late callbacks from an old page. JVM policy tests and private type checks
are not proof of device gesture/rendering behavior.
