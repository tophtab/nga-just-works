# Account-owned post vote choice overlay

Use this contract for LikeTask, PostVoteService/Repository/Rows, the presenter
vote callback and ArticleListFragment vote binding. It applies to both appearances
without changing either reader's visuals.

## Data and request identity

- Persist only my choice (-1, 0, 1), including explicit cancellation 0, in the
  separate private `post-vote-v1` preference file. Never persist cookies or auth
  fingerprints there. Do not serialize the transient row field into the server
  protocol/cache JSON.
- Key by stable account UID, thread ID and reply ID. A root pid0 is valid only
  with independently known root floor0; unknown floor metadata is not a root.
  Never use adapter position or account index as durable identity.
- Capture immutable owner/Cookie and epoch when dispatching. Use the captured
  Cookie for the request, not whichever account is active at interception time.
  Same-key requests are single-flight; parameters are not mutated after sending.

## Settlement

- Optimistic choice is temporary. Persist only a validated, successful server
  result, process it once, and roll back failure. Invalid or malformed deltas are
  failure; no speculative retry sends a second mutation.
- Preserve generic response decoding contracts separately from strict mutation
  confirmation. A nullable generic decoder is not evidence of a successful vote.
- Rebinding/reopening overlays the stored choice, never replays a score delta.
  Server totals are not my-choice evidence. The current read protocol does not
  return authoritative my-choice, so default row0 cannot erase a saved choice.

## Account and view lifecycle

LiveData notification is not necessarily an account change. Same-index selection
or editing an inactive account may emit while owner/Cookie remain unchanged.
Collect immutable snapshots and settle after activeUser assignment; only real
session changes advance the epoch. Preserve intermediate A→B→A transitions in
one main turn, rather than comparing only the final A. Queue completion while
session notification is pending and recheck credentials before settlement.

Separate retained model validity from View lifetime. After a valid-account
completion, apply once only to the captured ThreadData/row identity when it is
still retained. A rebuilt View displaying that same model may rebind its score;
a newly loaded equal-ID row must not receive the old delta. Old View generations
must not receive callbacks or toasts. Cancellation after View recreation must
restore both the choice and score, not decrement a model that missed its increment.

## Verification

Repository/transport/rows tests cover reopen, explicit zero, failed writes,
malformed deltas, duplicate callbacks, owner isolation and score overlay rules.
UserManager/service and presenter boundary regressions additionally cover
same-index/inactive-account notification, intermediate account changes, pending
completion, and View reconstruction with the same versus a replaced model.
Private JVM Android/lifecycle substitutes do not establish real device behaviour.
Do not send real forum votes merely to manufacture an acceptance screenshot;
report the live mutation boundary as untested unless explicitly exercised.
