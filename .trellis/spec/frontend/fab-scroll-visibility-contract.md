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
| `FabScrollController` | Android-free direction, injected pixel threshold, owner identity, eligibility, reset/dispose; emit only visibility flips |
| `RecyclerUserScrollSource`, `FabRecyclerScrollBinding` | Consumed nonzero RecyclerView Y only during DRAGGING or its user-origin SETTLING; ignore layout/programmatic scroll, cancel before app-driven jumps/refresh, detach on view destruction |
| `FabScrollPreferenceBinding`, `FabScrollVisibility` | View-lifetime preference observation; restore immediately on settings-off; preserve Material `userSetVisibility` |
| `TopicSearchFragment` / `TopicListFragment` | List view owns the controller; reset on top, refresh and reentry; close listeners and bridge observer |
| `MiuixTopicList` / bridge / host | LazyColumn `nestedScroll.onPostScroll` reports UserInput child consumption, negative Compose Y becomes positive browsing-down; only `fabVisible` flips reach Compose state |
| `ArticleListFragment` | Report only from the live/resumed source View; cancel programmatic anchor/top/refresh scroll and detach binding |
| `ArticleTabFragment` | Parent owns reply visibility; selected child identity, source View, page and reader generation gate callbacks; reset both `onPageSelected` and suppressed-callback `renderReaderState` selection paths |
| `MiuixReaderTabsState` / reader shell | `replyVisible` is presentation-only and ANDed with the existing nonnull `onReply`; cached/search reader callbacks remain absent |

Downward consumption accumulates approximately 24dp in one direction before
hiding. Upward consumption has the same threshold; reversing direction discards
the old distance. At top, page/view/generation changes, refresh and settings-off
reset. Non-user and refresh motion cannot hide a button. The unused legacy
`ScrollAwareFabBehavior` must not be reattached.

## Behavioral test owner and actual evidence

`FabScrollControllerTest` is the primary JVM owner for default-off behavior,
consumed direction accumulation/reversal, injected threshold, top/page/settings
reset, unavailable action protection, stale owner rejection, one callback per
visibility flip, disposal and user-origin RecyclerView fling provenance.

The initial production API preserved the old always-visible behavior. Compiling
that production source and running the real JUnit test produced a behavioral
RED: **9 tests, 6 assertion failures**. After implementing the policy the same
runner produced GREEN: **9 tests, 0 failures**. This is not a missing-symbol or
missing-runtime RED.

The behavioral tests are checked into the repository, so their policy and
Android gesture assertions can run without private runner scripts or cached
compiler outputs. Local RED/GREEN snapshots and one-off type-check logs are
not part of the source distribution. Before committing, run the full serialized
Gradle gate and the relevant device tests rather than treating those private
checks as a substitute.

Manual source review checks the adapter/Compose forwarding and teardown rather
than pinning source spelling in brittle tests.

## Remaining Android acceptance

The parent must run its serialized Debug compile/test gate and explicitly
requested device checks. Exercise both appearances and both post/reply actions:
default off; down/up below/above threshold; user fling vs programmatic jump;
pull-refresh, rebound, anchor restoration; top, pager swipe and reader-state
jump; toggling off while hidden; cached/no-action pages; repeated view recreation
and late callbacks from an old page. JVM policy tests and private type checks
are not proof of device gesture/rendering behavior.
