---
name: aibi
description: "Implement or update an AI Browser Interface (AIBI): an in-app browser integration on Apple (iOS/macOS) or Android that reuses the user's authenticated AI-service web session (Gemini, ChatGPT, Claude), submits prompt tasks, monitors generation stability, and returns extracted text to the host app with seamless visible takeover. Use when the user says AIBI, AI Browser Interface, or asks to connect external AI websites via an internal browser; do not use for official REST API integrations."
---

# AIBI — AI Browser Interface Implementation Kit

An **AI Browser Interface (AIBI)** is a client-side architecture that leverages the user's authenticated web session on an external AI provider's official portal (Google Gemini, OpenAI ChatGPT, Anthropic Claude). AIBI injects prompt tasks, monitors streaming output via structured DOM observation, verifies multi-poll completion stability, and extracts cleaned text into the host application—without requiring third-party API keys or intercepting user passwords, and providing immediate visible user takeover whenever automation stalls.

## Canonical Project and Scope Boundary

The canonical, continuously evolving AIBI knowledge project is `/Users/armsone/git/AIBI`. At the start of an AIBI implementation or provider-maintenance task, read:

1. `/Users/armsone/git/AIBI/docs/portable-contract.md`
2. `/Users/armsone/git/AIBI/docs/provider-change-playbook.md`
3. the matching `/Users/armsone/git/AIBI/profiles/<host>.md`, when present

Treat this installed skill as the executable snapshot and the AIBI project as the maintained source of truth. After learning a reusable fix, update the project first and synchronize the relevant skill reference, runtime, provider registry, fixture, or asset before declaring the work complete.

Keep these scopes strictly separate:

- **Portable AIBI**: session reuse, three-state login truth, hidden/visible execution, safe takeover, prompt/media transport capability, verified submission, streaming stability, extraction, cancellation, security, and provider-change adaptation.
- **Host profile**: provider order, exact wording, character limits, result validation, button topology, screen placement, theme, icons, camera workflow, preview, and other product behavior.
- **Out of AIBI**: unrelated app features such as software-update UI. Do not add them to the portable contract merely because they were discussed while implementing AIBI.

When the user gives mixed instructions in one conversation, classify each instruction into these three scopes before editing. A host-specific detail may be recorded in that host profile but must not silently become the default for the next app.

## Mandatory User-Visible Outcome

An AIBI integration is complete only when the target app delivers all applicable outcomes from the canonical portable contract: truthful login state and automatic login dismissal, hidden mode that remains hidden with host progress, visible mode from task start, user-action-only takeover, verified submission, stable final-result extraction, exactly-once host commit, an always-visible cancel action during execution, a finite post-submission timeout (portable default 119 seconds) shown as a `1:59 → 0:00` countdown and decreasing progress bar, safe cancellation/error handling, ordered atomic attachment of up to twenty normalized image copies when a host explicitly opts in (eight remains the conservative default), and provider drift isolation. Build success alone is never completion.

---

## AIBI 0.5.4 stability maintenance

Renderer loss must terminate the current operation without automatic resubmission. Native Android adapters release only the dead owned WebView and return handled; Apple adapters stop the active wait and reject late runtime results. Preserve the same live conversation for a host-rejected result or extraction timeout. Login probes use a real attached viewport, bounded JavaScript completion, and a distinct inconclusive state. Current HanTool (formerly HTT-MacOS and Barobogi-MacOS) source is the integrated mail/screen translation host; the `mailtranslator` consumer ID is retained only for compatibility. Host sources are authoritative; never overwrite newer app behavior with historical distribution snapshots. Current ChatGPT mobile navigation uses an exact closed-sidebar control distinct from desktop; reject hidden clones and ambiguous candidates. Form-less composers require a bounded nearest ancestor containing one visible editor and a unique semantic attach/send control, with a hard rejection of ambiguity and conversation history. Validate the complete JavaScript after native string-literal expansion; parsing raw embedded snippets misses Swift escape errors that can prevent the entire observer from installing. All editor-selection paths must select the same connected visible editor, reject hidden or inert ancestors, and return no editor when none is eligible; never fall back to a hidden raw DOM match. Count current image preview tiles within that root, keep selector-family counts separate, and never replay native file selection through another transport after an uncertain successful selection. Cancellation must also dismiss a visible takeover sheet. A physical DenimDex synthetic-image round trip is recorded separately from other consumers and providers; do not generalize that success. See `docs/distribution-and-updates.md` for current paths and verification levels.

**DenimDex Android host authentication follow-up (2026-10-17):** Treat a collapsed account sidebar and expired hydration checks as separate from failed sign-in. Use exact closed-sidebar semantics, reject hidden or loading profile controls, and restart bounded positive checks after later user interaction. Keep this host-owned login presentation repair in the DenimDex profile; do not overwrite other consumers or infer authentication from a generic composer. Verification stages are recorded in `verification/2026-10-17-trifold-auth-followup.md` in the canonical project; an observed signed-in page alone does not prove automatic host dismissal.

## AIBI 0.5.5 iPhone repair and propagation

Source: Stargram iPhone (`aibi-stargram-0.5.5`). Collapsed mobile sidebars hide ChatGPT/Claude account markers; open only an exact semantic closed-sidebar control, bounded per page and only while no account, login or challenge marker exists, then re-probe the same strong account markers (never generic composer evidence). The device-observed Claude form is one visible exact open label with explicit `aria-expanded='false'`; stateless toggles, pin controls and generic menus are not ported. Gemini (Quill) input types with the native editing command, falls back to DOM paragraphs, and succeeds only on complete normalized equality. Before the first click, Gemini needs document complete, a unique enabled send control and the same live editor/text/attachment count on three existing polls spanning at least 900 ms (an inference-backed readiness gate, not a proven cause); a page that rewrote the text before load may receive at most three successful writes in total, never after dispatch. Provider generation seen before the automatic dispatch (possibly a manual send in the visible browser) latches per page: no refill or click afterwards, also after the stop indicator disappears; never fake an automatic `send_attempted` for it. DenimDex iPhone authenticates only from a visible, non-loading account marker (`authenticatedIndicator`) with login/challenge first and an explicit unknown end, never from runtime readiness. On WKWebView, only a committed new document restarts the task; same-document `didFinish` or a superseded navigation's failure must not. Verification levels: Stargram iPhone physical (Claude/ChatGPT/Gemini login, Gemini text, each provider one synthetic image to a native result with one automatic send); DenimDex iPhone 0.4.1 bundles the runtime with dormant Gemini paths, physical positive login probe, automatic login-sheet dismissal and one full three-photo ChatGPT appraisal pipeline (app pipeline, not appraisal accuracy); portable runtime source/static. Release 0.5.5 embeds only these iPhone consumers; Android adapters and the macOS mail host profile are deferred and not claimed. Details: `verification/2026-10-31-iphone.md`.

## AIBI 0.5.6 Android packaging and diagnostics alignment

Android Stargram distribution profile (`profiles/imanager/distribution/android/`) embeds Gemini stable-send, Claude collapsed-sidebar login detection, and OAuth child window maintenance with aligned bounded diagnostics (`navigation_blocked`, `navigation_finished`, `auth_window_opened`, `auth_window_closed`, `host_category` 0..6, `auth_window` 0..1, `main_frame` 0..1, `close_kind` 1..5). Actual physical device execution flows on Android and macOS are not proven yet. Reference: `verification/2026-11-01-embedding.md`.

## AIBI 0.5.9 Stargram webtoon image and photo return maintenance

Source: live Stargram hosts 2.8.3 (host profile `profiles/imanager/distribution/`; nothing promoted to `packages/`). Provider generated images may sit outside the assistant text node (ChatGPT, observed on iPhone and Android). Bind an image to the current request by a pre-send source baseline inside a bounded response area, excluding composer, user bubbles and navigation; never take an older image. Judge image readiness separately from text stability. On Android, Gemini kept image-block buttons inside the answer node, so strip page controls before reading text; iOS has no such filter, so a very short iOS result needs a real-text check. For Android Claude photos, use the direct file input in the hidden WebView, confirm previews with `[data-cds-composer-attachments-row] [data-cds-attachment]`, and never upload through a second transport after the file chooser already received the files. Auto-attach runs once per task. Before attaching, require a stable composer; remove only this app's own `aibi-NN.jpg` leftovers and leave a user draft for the user. Closing the AI screen during generation cancels the task instead of re-creating the hidden WebView. On iPhone, Claude's broad fallback `fieldset button[type='button']:not([disabled])` clicked a composer menu button before the real Send rendered (dialog opened, page inert, send unconfirmed); keep only send-specific selectors, wait for the button instead of clicking any enabled one, and record only the matched selector position. The same broad entry is still in `packages/providers/aibi-providers.json`, the macOS host profile and the Android Stargram list (its native claim also requires send meaning); review it before reuse. Image wait limits are host policy. Verification levels and open items: `verification/2027-01-01-stargram-webtoon-images.md`.

기존 호스트의 회귀·제공사 화면 변경을 다룰 때만 [유지보수 근거](references/maintenance-history.md)를 읽는다.

## AIBI 0.6.0 shared send and result decisions

Maintain `packages/runtime/aibi-gate.js` in the AIBI project. The installed copy is `assets/runtime/aibi-gate.js`. Use `docs/provider-change-playbook.md` and `python3 -B tools/gate_sync.py --check` to reconcile embedded blocks before host distribution. Run `node tests/gate.test.js` and `node tests/gate-integration.test.js` from the project. Installed HanTool verification also uses `--installed-mac` on the integration test and `swift tests/installed_mac_webkit.swift`. The common decision depends on host evidence. Keep generation tracking, attachment handling, final stability and result validation in the appropriate adapter. Record simulated and live evidence separately.

## 1. Quick Resource Router

### AIBI 0.5.0 submission and diagnostics

Copy the platform's `AIBIDiagnosticsStore.swift` or `AIBIDiagnosticsStore.kt` alongside its engine. Add it to the host build and connect a user-initiated Settings share action. Use the runtime and provider registry from the same release. A Send gesture is claimed once; until ready only readiness checks may repeat, and after dispatch only observation may repeat. Never interpret an empty composer as verified generation. Diagnostic sharing contains fixed stages and bounded integers, never prompts, answers, media, URLs, credentials, or raw errors. The canonical contract and platform guides specify cancellation and sanitized export.

**AIBI 0.5.1 maintenance note (Stargram only):** When Gemini or Claude lacks an enclosing form, search editor ancestors for a unique visible semantic send button; reject broad document/body/html queries and ambiguous or disabled candidates. Attachment preview fallback starts in the nearest shared ancestor of the current editor and unique semantic send button, rejecting history-containing scopes and document/body/html. Exact expected preview count remains unchanged, and selector-family counts are never summed across overlapping families. One-shot dispatch, cancellation, send ambiguity, and disabled guards are preserved, while common runtime and DenimDex remain unchanged. Android source is updated; physical-device behavior remains unverified.

**AIBI 0.5.2 maintenance note (portable, Apple adapter):** Gemini and Claude render no visible send button while the composer holds zero text and zero attachments (the exact state `composer_reset` prepares before any attachment). In the Apple adapter (`profiles/imanager/distribution/ios/ExternalAIBrowserView.swift`), `attachmentScope()` no longer returns `null` solely because `sendButton()` is absent or not yet visible; when the send button cannot be found, it falls back to `composerScope()`. In this Swift-injected script, `composerScope()` resolves strictly to `input.closest('form') || input.parentElement?.parentElement?.parentElement` (the direct 3rd ancestor, rather than an arbitrary search list). The fallback in `attachmentScope()` explicitly checks and rejects `scope === document`, `scope === document.body`, `scope === document.documentElement`, and `containsHistory(scope)`. If `safeRoot(attachmentScope())` is rejected or returns null, `resetComposerScript` yields `root_present: 0`, `composer_ready: 0`, and `reset_error: 0`; `prepareFreshComposer()` reports failure based on root and composer preparation readiness (`composer_ready == 1`), preventing automated attachment and submission. This fallback narrows the composer root when no send button exists yet; it does not claim unverified attachment count safety.

*Common JS Runtime Note:* The common JS runtime separates `composerRoot()` and `isSafeComposerRoot(node)` with a multi-step candidate chain (e.g. 3/2/1-ancestor climbs). Historically, the Apple adapter's injected script implemented `composerScope()` and `attachmentScope()` directly with a fixed 3-ancestor climb (`input.parentElement?.parentElement?.parentElement`) and inlined root/history guards.

See `fixtures/apple-empty-composer-missing-send.html` and `fixtures/apple-empty-composer-root-boundary.html` for sanitized synthetic DOM-state coverage (these fixtures are synthetic HTML test cases and do not represent physical-device execution evidence).

Select the appropriate resource based on your implementation objective:

| Implementation Goal | Primary Reference & Assets | Key Actions |
|---|---|---|
| **Adding AIBI to a New App** (Apple / Android) | • [Normative Core Contract](references/technical-contract.md)<br>• [Apple Adapter Guide](references/apple-platform-adapter.md) / [Android Adapter Guide](references/android-platform-adapter.md)<br>• [Host Integration Guide](references/host-integration-guide.md) | 1. Inspect app placement.<br>2. Copy & adapt [`assets/apple/AIBIEngine.swift`](assets/apple/AIBIEngine.swift) or [`assets/android/AIBIEngine.kt`](assets/android/AIBIEngine.kt).<br>3. Connect host result sink. |
| **Android Parity with iManager iPhone** | • [iManager iPhone Reference Profile](references/imanager-reference-profile.md)<br>• [Android Platform Adapter](references/android-platform-adapter.md)<br>• [`assets/android/AIBIEngine.kt`](assets/android/AIBIEngine.kt) | 1. Review the 17 verified iPhone behaviors.<br>2. Follow the 1:1 Android Parity Checklist.<br>3. Match UI progress row and timings. |
| **Using the Verified iManager Android Pattern** | • [iManager Android Implementation Reference](references/imanager-android-reference.md) | Reuse the tested file split and keep device/browser evidence explicitly separate from JVM/build verification. |
| **Updating DOM Selectors or Providers** | • [`assets/providers/aibi-providers.json`](assets/providers/aibi-providers.json)<br>• [`assets/runtime/aibi-browser-runtime.js`](assets/runtime/aibi-browser-runtime.js) | 1. Update semantic selector chains.<br>2. Verify quirks (Quill, ProseMirror, late hydration).<br>3. Keep core orchestrators untouched. |
| **Adding Ordered Multi-Image Tasks** | • [Multi-Image Attachment Contract](references/media-attachments.md)<br>• [`assets/apple/AIBIMediaPipeline.swift`](assets/apple/AIBIMediaPipeline.swift) / [`assets/android/AIBIMediaPipeline.kt`](assets/android/AIBIMediaPipeline.kt) | 1. Snapshot up to the host limit (eight by default, twenty opt-in).<br>2. Normalize copies sequentially.<br>3. Require every provider preview before submission. |
| **Responding to Provider UI/Result Drift** | • `/Users/armsone/git/AIBI/docs/provider-change-playbook.md` | 1. Identify the failed stage without logging private content.<br>2. Add sanitized state fixtures.<br>3. Change only the provider adapter where possible.<br>4. Verify hidden and visible device paths. |
| **Updating Installed Host Apps** | • `/Users/armsone/git/AIBI/docs/distribution-and-updates.md`<br>• `/Users/armsone/git/AIBI/consumers/<host>.json` | 1. Update the canonical package and host distribution.<br>2. Increment the AIBI version.<br>3. Run conflict-safe sync.<br>4. Run the host verification gate and record its level. |
| **Verifying & Testing an Integration** | • [Verification & Testing Reference](references/verification-and-testing.md) | 1. Follow the user's permitted verification scope; run test scenarios only when testing is explicitly authorized.<br>2. Audit logs for zero prompt/cookie leaks. |

---

## 2. Three-Layer Architecture

AIBI integrations are cleanly partitioned into three decoupled layers:

```
+-------------------------------------------------------------------------+
| Layer 3: Host Application & Reference Profiles                          |
|  - Host Composer, Provider Selector, Settings & Login UI                |
|  - Host Result Sink & Domain Validation Hook (e.g. character count)     |
|  - iManager iPhone Reference Profile & Android Parity Checklist         |
|  - References: host-integration-guide.md, imanager-reference-profile.md  |
+-------------------------------------------------------------------------+
                                   │
                                   ▼
+-------------------------------------------------------------------------+
| Layer 1: Normative Portable AIBI Core                                   |
|  - Lifecycle State Machine & Idempotent Transitions                     |
|  - Configurable Timing Profile & Multi-Poll Stability Reducer           |
|  - Origin Security Allowlist & Telemetry Sanitization                   |
|  - Reference: technical-contract.md                                     |
+-------------------------------------------------------------------------+
                                   │
                                   ▼
+-------------------------------------------------------------------------+
| Layer 2: Platform Adapters & In-Browser Runtime                         |
|  - Apple: WKWebView + WKWebsiteDataStore.default()                      |
|  - Android: WebView + CookieManager                                     |
|  - In-Browser Runtime: aibi-browser-runtime.js                          |
|  - Providers Registry: aibi-providers.json                              |
|  - References: apple-platform-adapter.md, android-platform-adapter.md    |
+-------------------------------------------------------------------------+
```

---

## 3. Pre-Implementation Inspection Checklist

Before writing code in a target application, inspect and align on:

1. **Placement & User Choice**:
   - Locate the prompt creation/composer screen.
   - Record the reference app's exact execution topology: whether a provider button runs immediately or selects a provider for a separate Run action. Preserve that topology literally; never introduce an extra selection or confirmation step for implementation convenience.
   - Record provider order, button enabled/disabled rules, progress-row placement, pending-result action, and every element that appears or disappears during execution.
   - Confirm where provider login management and the presentation preference (`Always show the AI browser` vs `Show only when action is needed`) should live in user settings.
2. **Platform & Session Storage**:
   - **Apple**: Ensure all `WKWebView` instances share `WKWebsiteDataStore.default()`.
   - **Android**: Ensure `CookieManager` is initialized with standard cookies and DOM storage enabled.
   - Treat provider session status as observed state, not a remembered guess. Settings must distinguish `checking`, `authenticated`, `login required`, and bounded `unknown` using positive page evidence; cookie presence and absence of a login button are not authentication proof.
   - Mount every settings status probe as an attached, off-screen browser with a real reference viewport (default 375×667). Never probe a modern provider SPA in an unattached WebView: it may skip layout or hydration and leave the UI stuck on `checking` even though opening the visible browser resolves immediately.
3. **Security & Origins**:
   - Enforce script origin allowlists (`allowedScriptOrigins`) and visible authentication origins (`allowedAuthOrigins`).
   - Never inject automation runtime scripts on third-party OAuth authentication domains.
4. **Result Destination & Validation**:
   - Implement the `AIBIResultSink` hook to validate domain formatting before the browser is automatically dismissed.
   - Never lose generated text; keep a manual copy and paste fallback in the composer.

## 4. Host-Parity Completion Gate

The browser engine and DOM automation are only part of AIBI. An integration is incomplete if the host app starts, presents, progresses, cancels, falls back, or returns results differently from its reference product.

- When porting an existing app, create an atomic host-flow contract before implementation: `entry gesture → task start → progress → fallback/error → result commit → dismissal/reset`.
- Treat direct provider buttons and `select provider → Run` as different functional contracts. Do not substitute one for the other.
- Verify the initial composer, disabled/ready provider row, hidden progress, visible takeover, error, and completed-result states with paired post-change captures. Verify each entry action with a runtime behavior trace.
- Verify login management as a closed loop: settings status → login surface → positive authenticated evidence → exactly-once dismissal → refreshed settings status. A browser that shows an authenticated provider page while retaining a login-required banner or remaining open fails parity.
- Preserve the login-status recipe when porting: use the same persistent browser store as the visible login surface; attach each probe to a real on-screen layout behind the opaque host surface rather than placing it off-screen; wait for main-frame navigation plus SPA hydration; evaluate provider-specific account markers, visible login controls, and visible challenge markers; publish `unknown` when the bounded probe ends without positive evidence instead of leaving `checking` indefinitely; and destroy every probe. A generic composer, `contenteditable`, send button, or other control that can appear on a logged-out public page is never authentication proof. In the visible login surface, repeat the positive check after each allowed main-frame navigation and during bounded hydration polling; on positive evidence flush the browser store, report success once, cancel stale callbacks, and dismiss exactly once. Do not infer authentication from cookies, URL shape, or absence of a login button.
- Time the settings probe on a real device. An authenticated provider that resolves only after manually opening its row, or remains indefinitely on `checking`, fails parity even if the visible login surface can detect the same session.
- When Android physical-device verification is authorized, install the exact tested APK on the designated phone with app data preserved, restart it, keep the display awake during the inspection session, and capture the affected states. A passed build with no successful device installation remains source-only evidence.
- Source inspection, unit tests, and successful builds may be reported as implemented, but never as AIBI parity complete without those captures and traces.
