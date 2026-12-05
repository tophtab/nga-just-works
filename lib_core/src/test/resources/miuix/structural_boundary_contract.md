# Miuix attribution structural-boundary RED handoff

## Evidence and stage boundary

This is a test-only first stage. `MiuixPostMetadata.java`, `HtmlCommentBuilder.java`, and both
Miuix CSS files were not edited. No Gradle, device, server, real forum request or credentials
were used. The newest user page/raw source was unavailable; new double/triple-BR cases are
explicitly synthetic, not captured data.

The existing actual HtmlConvertFactory synthetic export was replayed offline in Chromium.
At widths 360/768 in light/dark, the topic-attribution-only quote's first-body gap was:

| Source prefix | Quote bottom to first body text | Computed body line-height |
| --- | ---: | ---: |
| one BR, consumed | 2px | 38.4px |
| double BR, one left | 40.390625px | 38.4px |

Difference: 38.390625px. `.post-meta` margin-bottom was already 0 in that quote. The residual
gap is an inline BR line box after an already block-level attribution, not an unexplained
extra CSS margin. Removing the browser probe's historical `card.index === 3` exemption
produced real RED: 8/8 Miuix viewport/theme/input cases failed; 2 classic cases were controls.
The evidence is `.hermes/evidence/miuix-readpage-spacing/spacing-dom-regression.json`.
This only proves the bounded synthetic mechanism, not the latest user's exact source.

## Recognizable structural boundary

1. Require the complete existing metadata grammar: recognized target if present, valid
   `Post by` author/UID and timestamp. A numeric PID prefix alone is insufficient.
2. Once such a header is accepted, the contiguous prefix of **bare** BR tags (case-insensitive
   `<br>`, `<br/>`, `<BR />`) and ASCII HTML whitespace before the first body token is renderer
   structure. Remove BR tags for Miuix presentation; retain every whitespace character and
   leave the editable raw source untouched.
3. If all tokens between accepted quoted header and `[/quote]` are that prefix/whitespace,
   mark the quote `post-meta-only`. For an attribution-only quote at the **leading content
   boundary**, its closing tag may own the same bare-BR prefix before the first outside body
   token. Do not apply this closing rule to a nested quote encountered after outer prose.
4. Stop at text, entities/NBSP, comments, other tags, attributed/malformed BRs or any body
   token. Never resume scanning later in that paragraph. All double/triple BRs after the
   first actual body token are body-owned and remain exactly as written.
5. Classic rendering keeps its legacy header stripping and every source BR. An unrecognized
   header, or a plain leading BR without accepted metadata, must not trigger compaction.

The old tests `extraBlankLineAfterRecognizedHeaderIsBodyContent` and
`strippedPidHeaderPreservesEveryExtraBodyBreak` were intentionally superseded: preserving the
second immediate BR is the rejected behavior, not a safety requirement. Internal paragraph,
unrecognized-header, attributed-BR, plain-leading-BR and nested-outer-prose protections remain.

## Minimal second-stage production change (not implemented)

- Separate header recognition from separator ownership instead of letting `METADATA_HEADER`
  consume an optional single BR. Use one anchored bare-BR-run scanner at the accepted boundary,
  preserving whitespace. Do not use a whole-document `replaceAll` or trim body strings.
- Share that scanner with the Miuix comment path. Gate PID-header removal on the same complete
  metadata validation, not only `REPLY_HEADER`'s broad numeric-PID regex. Keep classic's existing
  `stripReplyHeader` path untouched.
- Mark truly metadata-only quotes after scanning the whole prefix, and remove the outside run
  only for a leading attribution-only quote. Keep the existing nested-outer-prose regression.
- CSS is not the first fix: the measured leftover is a full 38.4px line box while metadata-only
  margin is already 0. Keep the existing 8px prose margin / 6px comment header margin initially.
  The new `[size=142]` inline-wrapper cases and absolute gap ceilings detect any remaining
  inline/block strut. If independently RED after structural cleanup, use a renderer-owned body
  block/flow wrapper and narrowly scoped nonnegative CSS; do not globally block all spans,
  zero all quote/body line-heights, or use negative margins.

## Expected final HTML samples (contracts, not fabricated exports)

Given a complete header `H`, the following synthetic pairs must render identically in Miuix:

```text
[quote][b]H[/b]A<br/><br/>B[/quote]
[quote][b]H[/b]<br/><br/><br/>A<br/><br/>B[/quote]
=> <div class='quote' ...><div class='post-meta'>...</div>A<br/><br/>B</div>

[quote][b]H[/b][/quote]A<br/><br/>B
[quote][b]H[/b]<br/><br/>[/quote]<br/><br/><br/>A<br/><br/>B
=> <div class='quote post-meta-only' ...><div class='post-meta'>...</div></div>A<br/><br/>B

complete PID reply header + <br/><br/>A<br/><br/>B
=> ...comment-meta...</div><div class='comment-content'>A<br/><br/>B</div>...
```

## Parent-only JVM RED entry and export

Pass these Gradle task/filters to the parent's established exclusive wrapper (do not launch a
second Gradle process):

```text
:lib_core:testDebugUnitTest
--tests gov.anzong.androidnga.core.corebuild.MiuixPostSpacingRegressionTest
--tests gov.anzong.androidnga.core.corebuild.MiuixReadPageFixtureTest
```

Expected RED methods include:

- `recognizedHeaderConsumesDoubleAndTripleStructuralBreaksBeforeFirstBodyToken`
- `strippedPidHeaderConsumesDoubleAndTripleStructuralBreaksBeforeFirstBodyToken`
- `leadingMetadataOnlyQuoteCloseConsumesStructuralBreakRunBeforeFirstBodyToken`
- `structuralBreakRunKeepsEveryAsciiWhitespaceCharacter`
- `recognizedStructuralBreakRunStopsAtAttributedBreakOrFirstBodyMarkup`
- `numericPidWithoutCompleteMetadataIsNotStrippedInMiuixComments`
- the expanded `metadataOnlyMarkerComesFromTheRendererNotElementOnlyChild`

The new fixture export method `exportSyntheticStructuralBoundaryReadPagesForBothThemes`
runs actual `HtmlConvertFactory.convert -> ForumDecoder -> HtmlBuilder -> HtmlCommentBuilder`
with production assets. It emits zero/double/triple partners for ordinary/sized quotes,
stripped PID comments, topic attribution comments, metadata-only quote closing boundaries,
and quote bodies inside comments. It also emits body/attributed-BR/unrecognized/nested controls.
Only Android asset lookup/TextUtils boundaries are isolated, as in the existing exporter.

After the parent has run the exporter, from repo root:

```sh
node lib_core/src/test/resources/miuix/read_page_spacing_probe.cjs .
node lib_core/src/test/resources/miuix/read_page_boundary_probe.cjs .
```

New final-HTML/manifest/output paths: `.hermes/evidence/miuix-readpage-boundary/`.
The browser oracle asserts zero/double/triple first-line parity <=1px **and** absolute gap
ceilings, stable attribution-only quote height, internal paragraph BR-step ratios, attributed
BRs, unrecognized/plain leading BRs and outer paragraphs around a nested quote. It hashes
`.android.html` for classic before/after comparison. No body font override; input text sizes
remain characterization only, not a claim of native WebView textZoom/device verification.

JVM tests/new fixture export are intentionally pending the parent-only Gradle run. The default
shell has no discoverable Java runtime; no installation/workaround was attempted. Existing
fixture inputs/author strings used for classic hash comparison were kept unchanged.