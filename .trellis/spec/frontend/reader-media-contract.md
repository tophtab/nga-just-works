# Reader Video Rendering Contract

## 1. Scope / Trigger

Apply when changing shared article media decoding or video CSS. Normal and
compatibility readers, comments, and signatures reuse the existing HtmlData /
ForumDecoder chain; source text and editable content remain separate outputs.

## 2. Signatures

### Native reader viewport boundary

Miuix's AndroidView hosting the reader/container must use the bounded
`readerContentViewport()` modifier. AndroidView does not clip native WebView
hardware drawing by default; image invalidations can repaint an already drawn
toolbar/other sibling outside the native viewport. Clip the screen-sized host,
not each potentially very tall post. Do not use whole-document drawing,
software layers, offscreen preraster or disable recycling as a substitute.

Keep the existing same-HTML guard and retained per-page body ownership. The
viewport clip must not change DOM, image requests, click/long-click callbacks,
WebView lifetime, collapsibles, GIFs or classic rendering. Assert actual decoded
images and expected image pixels with a differently coloured host guard outside
the viewport. A plain background cannot count as a loaded image. Include a
negative-control run with the clip removed and preserve its actual pixel failure.
Static review and offline fixture success are not a claim that all OEM flicker
has been eliminated on the user's live thread.

### Native body backdrop replay boundary

Miuix reader hosts and the generic native `miuixViewShell` pass
`captureContentForBlur=false` to `MiuixPage`. The native body still draws normally
once; only its second draw into the backdrop recording is suppressed. Record
the opaque theme surface instead, so native-host toolbars use uniform page
colour and no longer dynamically sample WebView content. This is a deliberate
native-host visual downgrade; ordinary Compose pages and home OS4 keep dynamic
sampling. API29–32 keep their existing opaque fallback.

The thread's `menu_open_by_browser` action routes through
`FragmentTemplateActivity` / `ForumWebFragment`, not the dedicated reader shell.
Its generic `AndroidView` host must also use `clipToBounds()`. Review other
native view-shell consumers when changing this shared boundary; preserve the
non-Compose-facing entry-point signature, native lifecycle, and network logic.

For browser regression tests, distinguish an offline document rendered by the
real fragment from the live menu route. A 403 or zero-image response is blocked
online verification, not success. Settled-image scrolling checks do not cover
the entry transition or image-decoding phase; do not claim first-frame or all
OEM flicker is fixed from those checks.

Keep this separate from the viewport clip above: the clip fixes out-of-bounds
drawing, whereas suppressing native backdrop replay addresses the reproduced
large-area reader white flash. Validate the latter through the actual reported
URL input route and source-frame video, with capture restored as a negative
control. Offline Canvas draw counts alone do not prove live WebView stability.

```java
ForumBasicDecoder.decode(String content, HtmlData htmlData)
```

The added wire form is case-insensitive `[flash]./relative/path[/flash]`.
The common stylesheet is `lib_core/src/main/assets/html/style.css`.

## 3. Contracts

- Recognize the literal `./` prefix and a nonempty relative path. A candidate
  cannot span brackets or CR/LF. Validate with `java.net.URI`; reject scheme,
  authority, whitespace/control characters, illegal percent escapes, empty path
  segments, and dot/dot-dot segments (including mixed-case encoded dots).
  Preserve Unicode, valid query/fragment, percent spelling, and extensionless
  paths. Do not trim, repair, or infer missing prefixes.
- Convert valid spans independently; leave malformed/unknown spans readable.
  A valid inner tag may convert while malformed outer text remains. This is
  not a general nested BBCode parser.
- Use the existing complete `attachmentsPrefix` plus `relative.substring(1)`.
  Do not use URI.resolve or reduce the prefix to a host. Respect page-scoped
  auto selection, manual host preferences, and the HTTP-only img9 option as
  specified in [platform access rules](../backend/nga-platform-access-rules.md).
- Escape the complete URL as an HTML attribute, including ampersands and both
  quote types. Replacement is literal-safe: `$1` in a URL is not a regex group.
  Output has `controls` and no autoplay, event handlers, or new player.
- Keep preexisting typed video/audio and absolute Flash rules unchanged. The
  new rule runs after them. Attachment-list audio/video remain links; source
  and editor text retain the original tags.
- Common video CSS is `width:auto; max-width:100%; height:auto; display:block`.
  Preserve intrinsic ratio, keep small video at its natural width, allow tall
  portrait video, and use a separate line. Do not impose 16:9, fixed height,
  cropping, or full-width stretching. Audio/theme rules remain unchanged.

## 4. Validation & Error Matrix

| Input/action | Required result |
| --- | --- |
| Valid relative tag | One controls video with complete resolved prefix |
| Adjacent valid and invalid tags | Convert valid spans without losing surrounding text |
| Empty/absolute/traversal/unknown typed candidate | New rule does not guess a URL |
| Single quote, ampersand or dollar in valid URL | Attribute DOM value preserves literal URL |
| Different page prefixes or manual host | Each page uses its own authoritative prefix |
| Wide/portrait/small video | Container width cap, intrinsic ratio, no forced upscaling |
| Missing metadata, codec failure or remote outage | No claim of playback from layout/HTML tests |

## 5. Good/Base/Bad Cases

- Good: `[flash]./mon_example/video?x=1&amp;y=2[/flash]` renders with the
  page's full attachment prefix and a single layer of attribute escaping.
- Base: an unknown or malformed tag stays text; other valid tags still render.
- Bad: use an unescaped regex dot, greedy cross-tag matching, guessed CDN,
  URI.resolve that drops a prefix path, or an interpolated regex replacement.

## 6. Tests Required

Run the production decoder with nonempty HtmlData, including adjacent/nested
malformed spans, Unicode, query/fragment, encoded dots, quotes/dollars,
typed/audio/absolute baselines and source preservation. Keep normal/compat
parser and complete attachment-prefix flow regressions. Offline browser tests
load actual CSS and local media at 320/360/768 CSS px in normal, quote, table,
and expanded collapsed content, checking dimensions, ratios, line breaks,
small-video width, audio, and both themes. Block external requests. Browser
layout is not Android device playback/fullscreen or CDN availability evidence.

## 7. Wrong vs Correct

Wrong: match `.(.*?)` as a relative prefix and substitute the captured URL into
an unescaped regex replacement or raw single-quoted HTML attribute.

Correct: require literal `./`, validate each candidate path, append untouched
text between valid spans, and HTML-escape the entire complete URL before adding
it with StringBuilder.
