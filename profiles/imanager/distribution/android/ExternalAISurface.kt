package com.armsone.imanagerai.ui.externalai

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.armsone.imanagerai.design.BrandTheme
import com.armsone.imanagerai.design.LocalAppAppearance
import com.armsone.imanagerai.model.AppAppearance
import com.armsone.imanagerai.service.DirectAIProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ExternalAISurface(
    provider: DirectAIProvider,
    mode: ExternalAISurfaceMode,
    prompt: String = "",
    attachments: List<ExternalAIAttachment> = emptyList(),
    fallbackReason: ExternalAIFallbackReason? = null,
    onClose: () -> Unit,
    onLoginSuccess: () -> Unit = {},
    onImport: (String) -> Unit = {},
    onImportWithImage: ((String, ByteArray?) -> Unit)? = null,
    expectImage: Boolean = false,
    onSubmitted: () -> Unit = {},
    onError: (String?) -> Unit = {},
    autoImportOnComplete: Boolean = true,
    appearance: AppAppearance = LocalAppAppearance.current
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val diagnostics = remember { ExternalAIDiagnosticsStore(context) }
    val diagnosticRun = remember(provider, mode, prompt) { diagnostics.start(provider.name) }
    var taskCancelled by remember { mutableStateOf(false) }
    var hasDispatchedPrompt by remember { mutableStateOf(false) }
    var taskInitialized by remember { mutableStateOf(false) }
    var baselineForSubmission by remember { mutableStateOf(0) }
    fun record(event: String, metrics: Map<String, Int> = emptyMap()) {
        diagnosticRun?.let { diagnostics.record(it, event, metrics) }
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var rendererDead by remember { mutableStateOf(false) }
    var popupWebViewRef by remember { mutableStateOf<WebView?>(null) }
    var activeFallbackReason by remember(fallbackReason) { mutableStateOf(fallbackReason) }
    var detectedFallbackReason by remember { mutableStateOf<ExternalAIFallbackReason?>(null) }
    val effectiveFallbackReason = activeFallbackReason ?: detectedFallbackReason
    var hasClosedOnAuth by remember { mutableStateOf(false) }

    val recoveryTracker = remember(provider) { ExternalAILoginRecoveryTracker(provider) }
    var detectedLoginLoop by remember { mutableStateOf(false) }
    var hasAttemptedRecovery by remember { mutableStateOf(false) }
    var isRecoveryInProgress by remember { mutableStateOf(false) }
    var showRecoveryConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(mode, diagnosticRun) {
        if (mode.isLogin) {
            record("login_started")
        }
    }

    fun handlePositiveAuthSuccess() {
        if (hasClosedOnAuth) return
        hasClosedOnAuth = true
        record("positive_auth_observed")
        activeFallbackReason = null
        detectedFallbackReason = null
        CookieManager.getInstance().flush()
        onLoginSuccess()
        onClose()
    }

    var pageProgress by remember { mutableFloatStateOf(0f) }
    var isPageReady by remember { mutableStateOf(false) }
    var isAutoFilling by remember { mutableStateOf(false) }
    var hasFilledPrompt by remember { mutableStateOf(false) }
    var fillFailed by remember { mutableStateOf(false) }
    var hasSubmittedPrompt by remember { mutableStateOf(false) }
    var submitFailed by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var latestAnswer by remember { mutableStateOf("") }
    var extractedAnswer by remember { mutableStateOf<String?>(null) }
    var hasImportedAnswer by remember { mutableStateOf(false) }
    var detectedErrorMessage by remember { mutableStateOf<String?>(null) }
    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var stabilityState by remember { mutableStateOf(ExternalAIStabilityState()) }
    var navigationGeneration by remember { mutableStateOf(0) }
    var nativeAttachmentBatch by remember { mutableStateOf(ExternalAINativeAttachmentBatch.EMPTY) }
    var nativeAttachmentPreparationFailed by remember { mutableStateOf(false) }
    var hasAttachedBatch by remember(attachments) { mutableStateOf(attachments.isEmpty()) }
    // 첨부는 작업당 자동 1회다. 실패해 넘어온 화면은 처음부터 사용자가 직접 확인한다.
    var attachAttempted by remember(attachments) {
        mutableStateOf(fallbackReason == ExternalAIFallbackReason.ATTACHMENT_FAILED)
    }
    var composerPrepared by remember(attachments) {
        mutableStateOf(fallbackReason == ExternalAIFallbackReason.ATTACHMENT_FAILED)
    }
    var sawEmptyComposer by remember(attachments) { mutableStateOf(false) }
    val fillEpoch = remember { intArrayOf(0) }

    // Visible OAuth child window. closeKind: 1 page closed itself, 2 user closed, 3 disallowed navigation,
    // 4 child renderer gone, 5 sheet teardown or parent loss.
    fun closeAuthWindow(closeKind: Int) {
        val child = popupWebViewRef ?: return
        popupWebViewRef = null
        child.stopLoading()
        child.webChromeClient = WebChromeClient()
        child.webViewClient = WebViewClient()
        (child.parent as? ViewGroup)?.removeView(child)
        // Destroy outside the child's own callback so WebView does not call back into a destroyed instance.
        Handler(Looper.getMainLooper()).post { child.destroy() }
        record("auth_window_closed", mapOf("close_kind" to closeKind))
        if (mode.isLogin && provider == DirectAIProvider.OPEN_AI) {
            recoveryTracker.onAuthWindowClosed(webViewRef?.url)
            if (recoveryTracker.isLoopDetected && !detectedLoginLoop) {
                detectedLoginLoop = true
                record("auth_loop_detected", mapOf("auth_roundtrips" to recoveryTracker.roundtripCount))
            }
        }
        // The opener can finish sign-in by postMessage plus an in-page route change (no main-frame load), so
        // the bounded page checks run once more on the already-loaded document.
        if (closeKind != 5 && isPageReady && !taskCancelled && !hasClosedOnAuth && webViewRef != null) {
            navigationGeneration += 1
        }
    }

    LaunchedEffect(attachments) {
        nativeAttachmentPreparationFailed = false
        record("media_preparation_started", mapOf("expected_count" to attachments.size))
        runCatching {
            withContext(Dispatchers.IO) {
                ExternalAINativeAttachmentBatch.prepare(context, attachments)
            }
        }.onSuccess {
            nativeAttachmentBatch = it
            record("media_prepared", mapOf("prepared_count" to it.uris.size))
        }.onFailure {
            nativeAttachmentPreparationFailed = true
            record("media_preparation_failed")
        }
    }
    val batchForDisposal = nativeAttachmentBatch
    DisposableEffect(batchForDisposal) {
        onDispose { batchForDisposal.dispose() }
    }

    fun copyPromptToClipboard() {
        if (prompt.isNotBlank()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Stargram Prompt", prompt))
        }
    }

    fun importAnswer(text: String) {
        if (hasImportedAnswer || taskCancelled) return
        val cleaned = ExternalAIAnswerCleaner.clean(text, provider)
        if (cleaned.isBlank()) return
        hasImportedAnswer = true
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("Stargram Result", cleaned))
        record("result_applied", mapOf("response_length" to cleaned.length))
        record("run_completed")
        onImport(cleaned)
        onClose()
    }

    // One dispatch per task. Every subsequent pass only observes server generation evidence.
    suspend fun submitPromptWhenReady(wv: WebView, baselineCount: Int): Boolean {
        if (hasSubmittedPrompt) return true
        val started = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - started < 15_000L && !taskCancelled) {
            currentCoroutineContext().ensureActive()
            if (!hasDispatchedPrompt) {
                hasDispatchedPrompt = ExternalAIScripts.parseSubmissionDispatched(
                    wv.evaluateForAIBI(ExternalAIScripts.submissionStateScript())
                )
                if (!hasDispatchedPrompt) {
                    hasDispatchedPrompt = wv.dispatchAIBISubmitOnce(provider, attachments.size) { hasDispatchedPrompt = true }
                    if (hasDispatchedPrompt) record("send_attempted", mapOf("attempt" to 1))
                }
            }
            delay(700L)
            if (taskCancelled) return false
            diagnosticRun?.let { wv.drainAIBIDiagnostics(provider, diagnostics, it) }
            val verified = wv.evaluateForAIBI(ExternalAIScripts.verifySubmissionScript(provider, baselineCount))
            if (ExternalAIScripts.parseSubmissionVerified(verified)) {
                hasSubmittedPrompt = true
                isGenerating = true
                record("generation_started")
                onSubmitted()
                return true
            }
        }
        submitFailed = true
        taskCancelled = true
        wv.evaluateJavascript(ExternalAIScripts.cancelTaskScript(), null)
        record("send_timeout")
        record("run_failed")
        detectedErrorMessage = "전송 후 답변 시작을 확인하지 못했어요. 취소 후 다시 시도하거나 설정에서 진단 로그를 공유해 주세요."
        onError(detectedErrorMessage)
        return false
    }

    // 프롬프트 입력 시도
    suspend fun fillPrompt(wv: WebView, force: Boolean): Boolean {
        if (taskCancelled || hasDispatchedPrompt) return false
        val script = ExternalAIScripts.injectPromptScript(provider, prompt, force = force)
        val result = suspendCancellableCoroutine<String?> { cont ->
            wv.evaluateJavascript(script) { if (cont.isActive) cont.resume(it) }
        }
        val injection = ExternalAIScripts.parseInjectionResult(result)
        return if (injection.success && injection.inputFound) {
            hasFilledPrompt = true
            record("prompt_inserted", mapOf("prompt_length" to prompt.length))
            fillFailed = false
            wv.evaluateJavascript("if(document.activeElement){document.activeElement.blur();}", null)
            wv.clearFocus()
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(wv.windowToken, 0)
            if (activeFallbackReason == ExternalAIFallbackReason.MANUAL_INPUT_REQUIRED) {
                activeFallbackReason = null
            }
            if (detectedFallbackReason == ExternalAIFallbackReason.MANUAL_INPUT_REQUIRED) {
                detectedFallbackReason = null
            }
            true
        } else {
            if (force) fillFailed = true
            false
        }
    }

    // LOGIN 모드: 내비게이션 완료 및 늦은 하이드레이션 중 긍정적 인증 상태를 감지하여 자동 닫기
    LaunchedEffect(mode, navigationGeneration, isPageReady, taskCancelled, isRecoveryInProgress) {
        if (!mode.isLogin || hasClosedOnAuth || !isPageReady || taskCancelled || isRecoveryInProgress) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        val currentGen = navigationGeneration
        val currentWv = wv

        val currentUrl = currentWv.url
        if (!ExternalAISecurityPolicy.canInjectScript(currentUrl, provider)) {
            return@LaunchedEffect
        }

        if (detectedFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
            detectedFallbackReason = null
        }
        if (activeFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
            activeFallbackReason = null
        }

        val startTime = System.currentTimeMillis()
        // ChatGPT·Claude 모바일은 계정 표식이 접힌 사이드바 안에 있다(iPhone 실측). 증거가 전혀 없는 확인에서만,
        // 닫힘 상태가 명시된 정확한 사이드바 컨트롤을 이 페이지에서 최대 6번(두 번째 확인부터 격회) 연다.
        // 인증은 여전히 계정 표식으로만 판정한다.
        var ambiguousChecks = 0
        var sidebarClicks = 0
        while (isActive && !hasClosedOnAuth && !taskCancelled && !isRecoveryInProgress && webViewRef === currentWv && navigationGeneration == currentGen && System.currentTimeMillis() - startTime < 45_000L) {
            val checkUrl = currentWv.url
            if (!ExternalAISecurityPolicy.canInjectScript(checkUrl, provider)) {
                break
            }

            val authScript = ExternalAIScripts.checkAuthStatusScript(provider)
            val authRes = suspendCancellableCoroutine<String?> { cont ->
                currentWv.evaluateJavascript(authScript) { if (cont.isActive) cont.resume(it) }
            }

            if (taskCancelled || isRecoveryInProgress || webViewRef !== currentWv || navigationGeneration != currentGen || hasClosedOnAuth) return@LaunchedEffect
            val postCheckUrl = currentWv.url
            if (postCheckUrl != checkUrl || !ExternalAISecurityPolicy.canInjectScript(postCheckUrl, provider)) {
                break
            }

            val check = ExternalAIScripts.parseAuthCheckResult(authRes)
            if (check.authenticated) {
                handlePositiveAuthSuccess()
                return@LaunchedEffect
            } else if (check.hasChallenge) {
                detectedFallbackReason = ExternalAIFallbackReason.SECURITY_VERIFICATION
            } else if (check.hasLogin) {
                detectedFallbackReason = ExternalAIFallbackReason.LOGIN_REQUIRED
            } else {
                if (detectedFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                    detectedFallbackReason = null
                }
                ambiguousChecks++
                if (hasExplicitClosedSidebarReveal(provider) && sidebarClicks < 6 && ambiguousChecks % 2 == 0) {
                    val clicked = suspendCancellableCoroutine<String?> { cont ->
                        currentWv.evaluateJavascript(sidebarOpenScript(provider)) { if (cont.isActive) cont.resume(it) }
                    }
                    if (taskCancelled || webViewRef !== currentWv || navigationGeneration != currentGen || hasClosedOnAuth) return@LaunchedEffect
                    if (clicked == "true") sidebarClicks++
                }
            }

            delay(500L)
        }
    }

    // 메인 프레임 내비게이션 완료 시 자동 채우기 및 전송 루프 실행
    LaunchedEffect(navigationGeneration, nativeAttachmentBatch.uris.size, nativeAttachmentPreparationFailed, taskCancelled) {
        if (mode.isLogin || taskCancelled || (prompt.isBlank() && attachments.isEmpty()) || hasSubmittedPrompt || hasImportedAnswer) return@LaunchedEffect
        if (nativeAttachmentPreparationFailed) {
            fillFailed = true
            return@LaunchedEffect
        }
        if (attachments.isNotEmpty() && nativeAttachmentBatch.uris.size != attachments.size) return@LaunchedEffect
        nativeAttachmentBatch.resetDelivery()
        val wv = webViewRef ?: return@LaunchedEffect
        if (!ExternalAISecurityPolicy.canInjectScript(wv.url, provider)) return@LaunchedEffect
        if (!taskInitialized) {
            wv.evaluateForAIBI(ExternalAIScripts.beginTaskScript(attachments.size))
            wv.evaluateForAIBI(ExternalAIScripts.installDiagnosticsScript())
            taskInitialized = true
            record("browser_loaded")
        }
        if (hasDispatchedPrompt) {
            submitPromptWhenReady(wv, baselineForSubmission)
            return@LaunchedEffect
        }
        // 로드 중의 이동은 이 effect 를 다시 시작한다. 페이지가 끝난 뒤에만 작성창을 만진다.
        if (!isPageReady) return@LaunchedEffect
        // A navigation cancels this effect mid-loop; without the reset the sheet kept saying "채우는 중" on a
        // later login page. The epoch keeps a late cancelled finally from clearing a newer fill's flag.
        val epoch = ++fillEpoch[0]
        isAutoFilling = true
        try {
        fillFailed = false
        var baselineCaptured = false
        var baselineCount = 0
        var attachmentHandled = attachments.isEmpty() || hasAttachedBatch

        if (!composerPrepared) {
            val startsWithDraft = activeFallbackReason == ExternalAIFallbackReason.COMPOSER_HAS_DRAFT
            if (startsWithDraft || !wv.prepareFreshAIBIComposer(provider) { record("composer_cleared") }) {
                record("composer_draft_present")
                activeFallbackReason = ExternalAIFallbackReason.COMPOSER_HAS_DRAFT
                wv.awaitAIBIComposer(provider) { it.count == 0 && it.own == 0 }
                activeFallbackReason = null
            }
            composerPrepared = true
        }

        if (!attachmentHandled) {
            if (!attachAttempted) {
                attachAttempted = true
                record("attachment_started", mapOf("expected_count" to attachments.size))
                attachmentHandled = attachOrderedPhotosToProvider(wv, provider, attachments) {
                    nativeAttachmentBatch.hasDelivered
                }
                if (!attachmentHandled) {
                    record("attachment_failed")
                    record("manual_takeover")
                }
            }
            if (!attachmentHandled) {
                activeFallbackReason = ExternalAIFallbackReason.ATTACHMENT_FAILED
                isAutoFilling = false
                wv.awaitAIBIComposer(provider) { state ->
                    if (state.count == 0 && state.own == 0) sawEmptyComposer = true
                    state.count == attachments.size && (state.own == attachments.size || sawEmptyComposer)
                }
                activeFallbackReason = null
                detectedFallbackReason = null
                attachmentHandled = true
            }
            hasAttachedBatch = true
            record("attachment_ready", mapOf("attached_count" to attachments.size))
        }
        val startTime = System.currentTimeMillis()

        while (isActive && !taskCancelled && webViewRef === wv && System.currentTimeMillis() - startTime < 45_000L && !hasSubmittedPrompt && !hasImportedAnswer) {
            if (isPageReady) {
                if (!baselineCaptured) {
                    val baselineScript = ExternalAIScripts.recordBaselineScript(provider)
                    val baselineRes = suspendCancellableCoroutine<String?> { cont ->
                        wv.evaluateJavascript(baselineScript) { if (cont.isActive) cont.resume(it) }
                    }
                    baselineCount = ExternalAIScripts.parseBaselineCount(baselineRes)
                    baselineForSubmission = baselineCount
                    baselineCaptured = true
                }

                if (attachmentHandled || attachments.isEmpty()) {
                    if (fillPrompt(wv, force = false)) {
                        delay(350L)
                        if (submitPromptWhenReady(wv, baselineCount)) {
                            isAutoFilling = false
                            return@LaunchedEffect
                        }
                        isAutoFilling = false
                        return@LaunchedEffect
                    }
                }
            }
            delay(700L)
        }

        isAutoFilling = false
        if (!hasSubmittedPrompt) {
            fillFailed = true
        }
        } finally {
            if (fillEpoch[0] == epoch) isAutoFilling = false
        }
    }

    // 답변 관찰 루프
    LaunchedEffect(hasSubmittedPrompt, navigationGeneration, taskCancelled) {
        if (mode.isLogin || !hasSubmittedPrompt || hasImportedAnswer || taskCancelled) return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        if (!ExternalAISecurityPolicy.canInjectScript(wv.url, provider)) return@LaunchedEffect
        stabilityState = stabilityState.reset()

        while (isActive && !hasImportedAnswer && !taskCancelled && webViewRef === wv) {
            delay(700L)

            if (taskCancelled || webViewRef !== wv) return@LaunchedEffect
            diagnosticRun?.let { wv.drainAIBIDiagnostics(provider, diagnostics, it) }
            if (taskCancelled || webViewRef !== wv) return@LaunchedEffect
            val errorScript = ExternalAIScripts.extractErrorScript()
            val errorRes = suspendCancellableCoroutine<String?> { cont ->
                wv.evaluateJavascript(errorScript) { if (cont.isActive) cont.resume(it) }
            }
            if (taskCancelled || webViewRef !== wv) return@LaunchedEffect
            val domError = ExternalAIScripts.parseErrorResult(errorRes)
            if (domError.hasError && !domError.error.isNullOrBlank()) {
                val sanitized = ExternalAIErrorSanitizer.sanitize(domError.error, provider)
                record("generation_failed")
                taskCancelled = true
                wv.evaluateJavascript(ExternalAIScripts.cancelTaskScript(), null)
                detectedErrorMessage = sanitized
                isGenerating = false
                onError(sanitized)
                return@LaunchedEffect
            }

            val script = ExternalAIScripts.extractAnswerScript(provider, includeImage = expectImage)
            val answerRes = suspendCancellableCoroutine<String?> { cont ->
                wv.evaluateJavascript(script) { if (cont.isActive) cont.resume(it) }
            }
            if (taskCancelled || webViewRef !== wv) return@LaunchedEffect
            val poll = ExternalAIScripts.parsePollResult(answerRes)
            isGenerating = poll.generating

            if (poll.text.isNotBlank()) {
                latestAnswer = poll.text
            }

            val nextStability = ExternalAIStabilityReducer.step(stabilityState, poll, requireImage = expectImage)
            stabilityState = nextStability

            if (nextStability.isStable && nextStability.stableAnswer != null) {
                val stableText = nextStability.stableAnswer
                extractedAnswer = stableText
                if (autoImportOnComplete && !hasImportedAnswer) {
                    val imageBytes = if (expectImage) {
                        wv.captureExternalAIImage(provider, expectedImageUrl = poll.imageUrl)
                    } else null
                    if (expectImage && imageBytes == null && stableText.isBlank()) {
                        val msg = "웹툰 이미지를 가져오지 못했어요. 다시 시도해 주세요."
                        record("generation_failed")
                        taskCancelled = true
                        detectedErrorMessage = msg
                        isGenerating = false
                        onError(msg)
                        return@LaunchedEffect
                    }
                    if (onImportWithImage != null) {
                        hasImportedAnswer = true
                        record("result_applied", mapOf("response_length" to stableText.length))
                        record("run_completed")
                        onImportWithImage(stableText, imageBytes)
                    } else {
                        importAnswer(stableText)
                    }
                    return@LaunchedEffect
                }
            }
        }
    }

    // 남은 시간 역카운터
    LaunchedEffect(hasSubmittedPrompt, hasImportedAnswer, taskCancelled, expectImage) {
        if (hasSubmittedPrompt && !hasImportedAnswer && !taskCancelled) {
            val timeoutSeconds = if (expectImage) 180L else ExternalAITimerFormatter.GENERATION_TIMEOUT_SECONDS
            elapsedSeconds = 0L
            while (isActive && !hasImportedAnswer && !taskCancelled) {
                delay(1000L)
                elapsedSeconds += 1L
                if (elapsedSeconds >= timeoutSeconds) {
                    if (expectImage && latestAnswer.isNotBlank() && onImportWithImage != null && !hasImportedAnswer) {
                        hasImportedAnswer = true
                        record("result_applied", mapOf("response_length" to latestAnswer.length))
                        record("run_completed")
                        onImportWithImage(latestAnswer, null)
                        break
                    }
                    val message = if (expectImage) {
                        "3분 동안 웹툰 답변이 없어서 중단했어요. 다시 시도해 주세요."
                    } else {
                        "1분 59초 동안 답변이 없어서 중단했어요. 다시 시도해 주세요."
                    }
                    record("generation_failed")
                    taskCancelled = true
                    webViewRef?.evaluateJavascript(ExternalAIScripts.cancelTaskScript(), null)
                    detectedErrorMessage = message
                    onError(message)
                    onClose()
                    break
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler {
            val child = popupWebViewRef
            val wv = webViewRef
            if (child != null) {
                if (child.canGoBack()) child.goBack() else closeAuthWindow(2)
            } else if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                onClose()
            }
        }

        Column(
            Modifier
                .fillMaxSize()
                .background(BrandTheme.settingsBackground(appearance))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // 상단 바
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .background(BrandTheme.settingsSectionBackground(appearance))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("externalai.close")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "닫기",
                        tint = BrandTheme.labelPrimary(appearance)
                    )
                }

                Spacer(Modifier.width(4.dp))

                Column(Modifier.weight(1f)) {
                    Text(
                        if (mode.isLogin) { if (provider == DirectAIProvider.OPEN_AI) "ChatGPT" else "${provider.title} 로그인" } else "${provider.title}에서 만들기",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = BrandTheme.labelPrimary(appearance),
                        maxLines = 1
                    )
                    Text(
                        statusSubtitleText(
                            mode = mode,
                            provider = provider,
                            detectedErrorMessage = detectedErrorMessage,
                            hasImportedAnswer = hasImportedAnswer,
                            isGenerating = isGenerating,
                            hasSubmittedPrompt = hasSubmittedPrompt,
                            latestAnswer = latestAnswer,
                            isPageReady = isPageReady,
                            hasFilledPrompt = hasFilledPrompt,
                            submitFailed = submitFailed,
                            isAutoFilling = isAutoFilling,
                            fillFailed = fillFailed,
                            elapsedSeconds = elapsedSeconds,
                            timeoutSeconds = if (expectImage) 180L else ExternalAITimerFormatter.GENERATION_TIMEOUT_SECONDS
                        ),
                        fontSize = 12.sp,
                        color = if (detectedErrorMessage != null) BrandTheme.red else BrandTheme.labelSecondary(appearance),
                        maxLines = 1
                    )
                }

                if (!mode.isLogin) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (latestAnswer.isNotBlank() && !hasImportedAnswer) {
                            ActionButton(
                                title = "가져오기",
                                icon = Icons.Outlined.FileDownload,
                                testTag = "externalai.import",
                                appearance = appearance,
                                onClick = { importAnswer(latestAnswer) }
                            )
                        }
                        ActionButton(
                            title = "취소",
                            icon = Icons.Filled.Close,
                            testTag = "externalai.cancel",
                            appearance = appearance,
                            onClick = {
                                taskCancelled = true
                                webViewRef?.evaluateJavascript(ExternalAIScripts.cancelTaskScript(), null)
                                record("run_cancelled")
                                onClose()
                            }
                        )
                        ActionButton(
                            title = "문구 복사",
                            icon = Icons.Filled.ContentCopy,
                            testTag = "externalai.copyPrompt",
                            appearance = appearance,
                            onClick = { copyPromptToClipboard() }
                        )
                    }
                }
            }

            if (pageProgress in 0.01f..0.99f) {
                LinearProgressIndicator(
                    progress = { pageProgress },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = BrandTheme.accent
                )
            } else {
                HorizontalDivider(color = BrandTheme.divider(appearance))
            }

            if (!mode.isLogin && hasSubmittedPrompt && !hasImportedAnswer && detectedErrorMessage == null) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(BrandTheme.settingsSectionBackground(appearance))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val generationTimeoutSeconds = if (expectImage) 180L else ExternalAITimerFormatter.GENERATION_TIMEOUT_SECONDS
                    Row(Modifier.fillMaxWidth()) {
                        Text("답변을 기다리는 중", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        Text(
                            ExternalAITimerFormatter.formatWaitingStatus(elapsedSeconds, generationTimeoutSeconds),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ExternalAITimerFormatter.progress(elapsedSeconds, generationTimeoutSeconds) },
                        modifier = Modifier.fillMaxWidth(),
                        color = BrandTheme.accent
                    )
                }
            }

            // 폴백 사유 배너
            AnimatedVisibility(visible = effectiveFallbackReason != null) {
                effectiveFallbackReason?.let { reason ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(BrandTheme.settingsSectionBackground(appearance))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("externalai.fallbackBanner"),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = when (reason) {
                                ExternalAIFallbackReason.LOGIN_REQUIRED -> Icons.Filled.Warning
                                ExternalAIFallbackReason.SECURITY_VERIFICATION -> Icons.Filled.Shield
                                ExternalAIFallbackReason.ATTACHMENT_FAILED -> Icons.Filled.Photo
                                else -> Icons.Filled.Warning
                            },
                            contentDescription = null,
                            tint = BrandTheme.accent,
                            modifier = Modifier.size(20.dp).padding(top = 2.dp)
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                reason.bannerText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = BrandTheme.labelPrimary(appearance)
                            )
                            val detailText = if (
                                reason == ExternalAIFallbackReason.ATTACHMENT_FAILED && attachments.isNotEmpty()
                            ) {
                                "화면의 첨부 버튼으로 사진 ${attachments.size}장을 모두 추가하면 이어서 자동으로 진행돼요."
                            } else {
                                reason.detailText
                            }
                            if (detailText.isNotBlank()) {
                                Text(
                                    detailText,
                                    fontSize = 12.sp,
                                    color = BrandTheme.labelSecondary(appearance)
                                )
                            }
                        }
                    }
                }
            }

            // 오류 배너
            AnimatedVisibility(visible = detectedErrorMessage != null) {
                detectedErrorMessage?.let { err ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(BrandTheme.red.copy(alpha = 0.1f))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = BrandTheme.red, modifier = Modifier.size(16.dp))
                        Text(err, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BrandTheme.red, modifier = Modifier.weight(1f))
                    }
                }
            }

            // ChatGPT 로그인 루프 / 복구 안내 배너
            AnimatedVisibility(visible = mode.isLogin && provider == DirectAIProvider.OPEN_AI && detectedLoginLoop && !hasAttemptedRecovery) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(BrandTheme.settingsSectionBackground(appearance))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("externalai.loginRecoveryBanner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = BrandTheme.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "로그인이 반복되거나 멈췄나요?",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandTheme.labelPrimary(appearance),
                        modifier = Modifier.weight(1f)
                    )
                    ActionButton(
                        title = "ChatGPT 다시 연결",
                        icon = Icons.Filled.Refresh,
                        testTag = "externalai.loginRecoveryAction",
                        appearance = appearance,
                        onClick = { showRecoveryConfirmDialog = true }
                    )
                }
            }

            // WebView 표면
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.White)
            ) {
                if (!rendererDead) {
                AndroidView(
                    factory = { ctx ->
                        WebView.setWebContentsDebuggingEnabled(
                            (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
                        )
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                setSupportMultipleWindows(true)
                                loadWithOverviewMode = true
                                useWideViewPort = true
                                setSupportZoom(true)
                                builtInZoomControls = true
                                displayZoomControls = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                cacheMode = if (mode.isLogin && provider == DirectAIProvider.OPEN_AI) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
                                userAgentString = userAgentString.replace("; wv", "")
                            }

                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val targetUrl = request?.url?.toString()
                                    if (!ExternalAISecurityPolicy.isAllowedUrl(targetUrl, provider)) {
                                        record("navigation_blocked", mapOf(
                                            "host_category" to navigationCategory(targetUrl, provider),
                                            "auth_window" to 0,
                                            "main_frame" to if (request?.isForMainFrame == true) 1 else 0
                                        ))
                                        return true
                                    }
                                    val urlReason = ExternalAIFallbackClassifier.classifyUrl(targetUrl)
                                    if (urlReason != null) {
                                        detectedFallbackReason = urlReason
                                    } else if (ExternalAISecurityPolicy.isScriptOrigin(targetUrl, provider)) {
                                        if (detectedFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                                            detectedFallbackReason = null
                                        }
                                        if (activeFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                                            activeFallbackReason = null
                                        }
                                    }
                                    return false
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    super.onPageStarted(view, url, favicon)
                                    navigationGeneration += 1
                                    if (mode.isLogin && provider == DirectAIProvider.OPEN_AI) {
                                        recoveryTracker.onNavigation(url, isAuthWindow = false)
                                        if (recoveryTracker.isLoopDetected && !detectedLoginLoop) {
                                            detectedLoginLoop = true
                                            record("auth_loop_detected", mapOf("auth_roundtrips" to recoveryTracker.roundtripCount))
                                        }
                                    }
                                    isPageReady = false
                                    detectedErrorMessage = null
                                    val urlReason = ExternalAIFallbackClassifier.classifyUrl(url)
                                    if (urlReason != null) {
                                        detectedFallbackReason = urlReason
                                    } else if (ExternalAISecurityPolicy.isScriptOrigin(url, provider)) {
                                        if (detectedFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                                            detectedFallbackReason = null
                                        }
                                        if (activeFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                                            activeFallbackReason = null
                                        }
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    if (mode.isLogin && provider == DirectAIProvider.OPEN_AI) {
                                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                                        recoveryTracker.onNavigation(url, isAuthWindow = false)
                                        if (recoveryTracker.isLoopDetected && !detectedLoginLoop) {
                                            detectedLoginLoop = true
                                            record("auth_loop_detected", mapOf("auth_roundtrips" to recoveryTracker.roundtripCount))
                                        }
                                    }
                                    super.onPageFinished(view, url)
                                    cookieManager.flush()
                                    isPageReady = true
                                    navigationGeneration += 1
                                    record("navigation_finished", mapOf(
                                        "host_category" to navigationCategory(url, provider),
                                        "auth_window" to 0
                                    ))
                                    val urlReason = ExternalAIFallbackClassifier.classifyUrl(url)
                                    if (urlReason != null) {
                                        detectedFallbackReason = urlReason
                                    } else if (ExternalAISecurityPolicy.isScriptOrigin(url, provider)) {
                                        if (detectedFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                                            detectedFallbackReason = null
                                        }
                                        if (activeFallbackReason == ExternalAIFallbackReason.LOGIN_REQUIRED) {
                                            activeFallbackReason = null
                                        }
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    super.onReceivedError(view, request, error)
                                    if (request?.isForMainFrame == true) {
                                        val desc = error?.description?.toString() ?: "연결 실패"
                                        val sanitized = ExternalAIErrorSanitizer.sanitize("Network error: $desc", provider)
                                        detectedErrorMessage = sanitized
                                        onError(sanitized)
                                    }
                                }

                                // Renderer death must be acknowledged with destroy(); leaving the
                                // dead WebView attached/referenced after returning true is undefined
                                // per the WebViewClient contract.
                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: android.webkit.RenderProcessGoneDetail?
                                ): Boolean {
                                    val dead = view ?: return true
                                    // A late callback from an already-replaced/cleared view must not
                                    // clobber the state of a healthy current/replacement WebView.
                                    if (webViewRef !== dead) {
                                        (dead.parent as? ViewGroup)?.removeView(dead)
                                        dead.stopLoading()
                                        dead.destroy()
                                        return true
                                    }
                                    taskCancelled = true
                                    closeAuthWindow(5)
                                    webViewRef = null
                                    rendererDead = true
                                    (dead.parent as? ViewGroup)?.removeView(dead)
                                    dead.stopLoading()
                                    dead.destroy()
                                    val message = "표시 화면이 중단되어 작업을 멈췄어요. 다시 시도해 주세요."
                                    detectedErrorMessage = message
                                    isGenerating = false
                                    onError(message)
                                    return true
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                                    fileChooserParams: FileChooserParams
                                ): Boolean {
                                    if (taskCancelled || hasDispatchedPrompt) {
                                        filePathCallback.onReceiveValue(null)
                                        return true
                                    }
                                    return nativeAttachmentBatch.handleFileChooser(filePathCallback, fileChooserParams)
                                }

                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageProgress = newProgress / 100f
                                }

                                override fun onCreateWindow(
                                    view: WebView?,
                                    isDialog: Boolean,
                                    isUserGesture: Boolean,
                                    resultMsg: android.os.Message?
                                ): Boolean {
                                    // Real child window (portable contract 0.5.3, Mac Claude OAuth 2026-10-03): the
                                    // sign-in page returns its result to window.opener and closes itself. Loading the
                                    // popup URL in this view dropped the opener and left a blank Google callback on
                                    // Android. Same allowlist, no task scripts, at most one child.
                                    if (!isUserGesture || taskCancelled || hasClosedOnAuth) return false
                                    val target = view ?: return false
                                    if (target !== webViewRef || popupWebViewRef != null) return false
                                    val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                    val popup = WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT
                                        )
                                        settings.apply {
                                            javaScriptEnabled = true
                                            domStorageEnabled = true
                                            databaseEnabled = true
                                            setSupportMultipleWindows(false)
                                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                            userAgentString = target.settings.userAgentString
                                        }
                                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                        webChromeClient = object : WebChromeClient() {
                                            override fun onCloseWindow(window: WebView?) {
                                                if (window != null && window === popupWebViewRef) closeAuthWindow(1)
                                            }
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                popupView: WebView?,
                                                request: WebResourceRequest?
                                            ): Boolean {
                                                val targetUrl = request?.url?.toString() ?: return true
                                                if (targetUrl == "about:blank") return false
                                                if (ExternalAISecurityPolicy.isAllowedUrl(targetUrl, provider)) return false
                                                record("navigation_blocked", mapOf(
                                                    "host_category" to navigationCategory(targetUrl, provider),
                                                    "auth_window" to 1,
                                                    "main_frame" to if (request?.isForMainFrame == true) 1 else 0
                                                ))
                                                return true
                                            }

                                            // A first popup load can bypass shouldOverrideUrlLoading; refuse it here.
                                            override fun shouldInterceptRequest(
                                                popupView: WebView?,
                                                request: WebResourceRequest?
                                            ): WebResourceResponse? {
                                                val req = request ?: return null
                                                val requestUrl = req.url?.toString()
                                                if (!req.isForMainFrame || requestUrl == "about:blank" ||
                                                    ExternalAISecurityPolicy.isAllowedUrl(requestUrl, provider)
                                                ) return null
                                                return WebResourceResponse(
                                                    "text/plain", "UTF-8", 403, "Forbidden",
                                                    emptyMap(), ByteArrayInputStream(ByteArray(0))
                                                )
                                            }

                                            override fun onPageStarted(popupView: WebView?, url: String?, favicon: Bitmap?) {
                                                if (url == null || url == "about:blank" || popupView !== popupWebViewRef) return
                                                if (!ExternalAISecurityPolicy.isAllowedUrl(url, provider)) {
                                                    record("navigation_blocked", mapOf(
                                                        "host_category" to navigationCategory(url, provider),
                                                        "auth_window" to 1,
                                                        "main_frame" to 1
                                                    ))
                                                    closeAuthWindow(3)
                                                }
                                            }

                                            override fun onPageFinished(popupView: WebView?, url: String?) {
                                                if (popupView !== popupWebViewRef) return
                                                record("navigation_finished", mapOf(
                                                    "host_category" to navigationCategory(url, provider),
                                                    "auth_window" to 1
                                                ))
                                            }

                                            override fun onRenderProcessGone(
                                                popupView: WebView?,
                                                detail: android.webkit.RenderProcessGoneDetail?
                                            ): Boolean {
                                                val dead = popupView ?: return true
                                                if (dead === popupWebViewRef) {
                                                    closeAuthWindow(4)
                                                } else {
                                                    (dead.parent as? ViewGroup)?.removeView(dead)
                                                    dead.destroy()
                                                }
                                                return true
                                            }
                                        }
                                    }
                                    popupWebViewRef = popup
                                    record("auth_window_opened")
                                    if (mode.isLogin && provider == DirectAIProvider.OPEN_AI) {
                                        recoveryTracker.onAuthWindowOpened()
                                    }
                                    transport.webView = popup
                                    resultMsg.sendToTarget()
                                    return true
                                }
                            }

                            if (mode.isLogin && provider == DirectAIProvider.OPEN_AI) {
                                loadUrl(provider.url, mapOf("Cache-Control" to "no-cache", "Pragma" to "no-cache"))
                            } else {
                                loadUrl(provider.url)
                            }
                            webViewRef = this
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("externalai.webview")
                )
                }
                popupWebViewRef?.let { child ->
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(BrandTheme.settingsBackground(appearance))
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(BrandTheme.settingsSectionBackground(appearance))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${provider.title} 공식 로그인 창",
                                fontSize = 12.sp,
                                color = BrandTheme.labelSecondary(appearance),
                                maxLines = 1,
                                modifier = Modifier.weight(1f)
                            )
                            ActionButton(
                                title = "로그인 창 닫기",
                                icon = Icons.Filled.Close,
                                testTag = "externalai.authWindowClose",
                                appearance = appearance,
                                onClick = { closeAuthWindow(2) }
                            )
                        }
                        key(child) {
                            AndroidView(
                                factory = { child },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("externalai.authWindow")
                            )
                        }
                    }
                }
                if (isRecoveryInProgress) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.25f))
                            .clickable(enabled = true) {}
                    )
                }
            }
        }

        if (showRecoveryConfirmDialog) {
            Dialog(
                onDismissRequest = { if (!isRecoveryInProgress) showRecoveryConfirmDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = BrandTheme.settingsSectionBackground(appearance),
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "ChatGPT 다시 연결",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = BrandTheme.labelPrimary(appearance)
                        )
                        Text(
                            "ChatGPT 로그인 정보만 초기화하고 공식 홈으로 다시 연결할까요?\n(Google 계정이나 다른 AI 로그인 상태는 유지돼요)",
                            fontSize = 14.sp,
                            color = BrandTheme.labelSecondary(appearance),
                            lineHeight = 20.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showRecoveryConfirmDialog = false },
                                enabled = !isRecoveryInProgress
                            ) {
                                Text("취소", color = BrandTheme.labelSecondary(appearance))
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(
                                onClick = {
                                    if (!hasAttemptedRecovery && !isRecoveryInProgress) {
                                        hasAttemptedRecovery = true
                                        isRecoveryInProgress = true
                                        scope.launch {
                                            record("auth_recovery_started", mapOf("recovery_attempt" to 1))
                                            closeAuthWindow(2)
                                            isPageReady = false
                                            navigationGeneration += 1
                                            val capturedWv = webViewRef
                                            capturedWv?.stopLoading()
                                            val resetResult = ExternalAILoginRecovery.clearChatGPTCookiesScoped()
                                            isRecoveryInProgress = false
                                            showRecoveryConfirmDialog = false
                                            if (taskCancelled || webViewRef !== capturedWv) {
                                                return@launch
                                            }
                                            if (resetResult.success) {
                                                val recoveryResultCode = if (resetResult.partial) 2 else 1
                                                record("auth_recovery_completed", mapOf(
                                                    "recovery_result" to recoveryResultCode,
                                                    "cookie_callback_count" to resetResult.completedCount
                                                ))
                                                if (resetResult.partial) {
                                                    detectedErrorMessage = "일부 로그인 정보가 남아 있을 수 있어요. 다시 열린 화면을 확인해 주세요."
                                                }
                                                recoveryTracker.reset()
                                                detectedLoginLoop = false
                                                capturedWv?.let { wv ->
                                                    wv.settings.cacheMode = WebSettings.LOAD_NO_CACHE
                                                    wv.loadUrl(provider.url, mapOf("Cache-Control" to "no-cache", "Pragma" to "no-cache"))
                                                }
                                            } else {
                                                record("auth_recovery_failed", mapOf("recovery_result" to 0))
                                                detectedErrorMessage = "로그인 초기화에 실패했어요. 잠시 후 다시 시도해 주세요."
                                            }
                                        }
                                    }
                                },
                                enabled = !isRecoveryInProgress
                            ) {
                                if (isRecoveryInProgress) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = BrandTheme.accent
                                    )
                                } else {
                                    Text("확인", color = BrandTheme.accent, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!hasImportedAnswer && !taskCancelled) record("run_cancelled")
            taskCancelled = true
            webViewRef?.evaluateJavascript(ExternalAIScripts.cancelTaskScript(), null)
            closeAuthWindow(5)
            webViewRef?.let { wv ->
                wv.stopLoading()
                wv.destroy()
            }
            webViewRef = null
        }
    }
}

/** Android WebView에 정규화된 사진을 작은 호출로 옮긴 뒤 한 번의 change 이벤트로 커밋한다. */
internal suspend fun attachOrderedPhotosToProvider(
    webView: WebView,
    provider: DirectAIProvider,
    attachments: List<ExternalAIAttachment>,
    timings: ExternalAITimingProfile = ExternalAITimingProfile.DEFAULT,
    chooserDelivered: () -> Boolean = { false }
): Boolean {
    currentCoroutineContext().ensureActive()
    if (attachments.isEmpty()) return true
    if (attachments.size !in 1..8) return false
    val ordered = attachments.sortedBy { it.sourceIndex }
    val deadline = System.currentTimeMillis() + timings.attachmentTimeoutMs
    val baselineRaw = webView.evaluateForAIBI(
        ExternalAIScripts.checkAttachmentConfirmedScript(provider, ordered.size)
    )
    val baselineCount = ExternalAIScripts.parseAttachmentPreviewCount(baselineRaw)
    val expectedTotal = baselineCount + ordered.size
    Log.d(
        "AIBIAttachmentCount",
        "provider=${provider.name} baseline=$baselineCount expected=$expectedTotal"
    )

    // ChatGPT may expose a hydrated image input before its attachment menu is opened. Prefer it
    // when available; otherwise open the nested `+ -> Photos` flow without promoting the hidden
    // browser above the opaque host surface.
    // Claude·ChatGPT 는 파일 입력에 바로 넣는다. 2027-01 실기기: 숨은 WebView 에서 + 메뉴를 눌러도 파일
    // 패널이 열리지 않았고, 메뉴가 열린 동안 작성창이 가려져 미리보기가 0장으로 읽혔다.
    val directInputOnly = provider == DirectAIProvider.CLAUDE || provider == DirectAIProvider.OPEN_AI
    var observedCount = baselineCount
    while (!directInputOnly && observedCount < expectedTotal && System.currentTimeMillis() < deadline) {
        // Other providers use the trusted native-touch path because some sites reject
        // HTMLElement.click(). Navigation can finish before the provider hydrates its attachment portal. Keep the
        // browser hidden and retry instead of exposing the visible fallback immediately.
        if (!webView.openAttachmentChooserWithTrustedTouch(provider)) {
            delay(timings.attachmentCadenceMs)
            continue
        }
        val previousCount = observedCount
        val nativePreviewWaitMs = if (provider == DirectAIProvider.GEMINI) 20_000L else 6_000L
        val nativeStepDeadline = minOf(deadline, System.currentTimeMillis() + nativePreviewWaitMs)
        var lastLoggedCount = observedCount
        while (System.currentTimeMillis() < nativeStepDeadline) {
            val state = webView.evaluateForAIBI(
                ExternalAIScripts.checkAttachmentConfirmedScript(provider, expectedTotal)
            )
            observedCount = ExternalAIScripts.parseAttachmentPreviewCount(state)
            if (observedCount != lastLoggedCount) {
                Log.d(
                    "AIBIAttachmentCount",
                    "provider=${provider.name} observed=$observedCount expected=$expectedTotal"
                )
                lastLoggedCount = observedCount
            }
            if (observedCount == expectedTotal) return true
            if (observedCount > previousCount) break
            delay(timings.attachmentCadenceMs)
        }
        if (observedCount <= previousCount) break
    }

    // 파일 패널이 이미 사진을 받았다면 미리보기만 더 기다린다. 다시 올리면 같은 사진이 두 장이 된다.
    if (chooserDelivered()) {
        while (System.currentTimeMillis() < deadline) {
            val state = webView.evaluateForAIBI(
                ExternalAIScripts.checkAttachmentConfirmedScript(provider, expectedTotal)
            )
            if (ExternalAIScripts.parseAttachmentPreviewCount(state) == expectedTotal) return true
            delay(timings.attachmentCadenceMs)
        }
        return false
    }

    // Keep the standard DataTransfer path as a provider-compatible fallback.
    var inputReady = false
    while (!inputReady && System.currentTimeMillis() < deadline) {
        val raw = webView.evaluateForAIBI(ExternalAIScripts.prepareAttachmentInputScript(provider))
        inputReady = ExternalAIScripts.parseAttachmentResult(raw).inputFound
        if (!inputReady) delay(timings.attachmentCadenceMs)
    }
    if (!inputReady) return false

    val begun = ExternalAIScripts.parseAttachmentResult(
        webView.evaluateForAIBI(ExternalAIScripts.beginAttachmentBatchScript(ordered.size))
    )
    if (!begun.success) return false
    for ((index, attachment) in ordered.withIndex()) {
        val appended = ExternalAIScripts.parseAttachmentResult(
            webView.evaluateForAIBI(ExternalAIScripts.appendAttachmentToBatchScript(attachment))
        )
        if (!appended.success || appended.acceptedCount != index + 1) return false
    }
    val committed = ExternalAIScripts.parseAttachmentResult(
        webView.evaluateForAIBI(ExternalAIScripts.commitAttachmentBatchScript(provider))
    )
    if (!committed.success || committed.acceptedCount != ordered.size) return false

    while (System.currentTimeMillis() < deadline) {
        val raw = webView.evaluateForAIBI(
            ExternalAIScripts.checkAttachmentConfirmedScript(provider, ordered.size)
        )
        if (ExternalAIScripts.parseAttachmentConfirmed(raw)) {
            Log.d(
                "AIBIAttachmentCount",
                "provider=${provider.name} observed=${ordered.size} expected=${ordered.size} path=data-transfer"
            )
            return true
        }
        delay(timings.attachmentCadenceMs)
    }
    return false
}

internal suspend fun WebView.dispatchAIBISubmitOnce(provider: DirectAIProvider, expectedCount: Int, onClaimed: () -> Unit = {}): Boolean {
    currentCoroutineContext().ensureActive()
    val point = ExternalAIScripts.parseSubmitPoint(evaluateForAIBI(ExternalAIScripts.claimNativeSubmissionScript(provider, expectedCount)))
        ?: return false
    currentCoroutineContext().ensureActive()
    onClaimed()
    dispatchTrustedTap(point)
    return true
}

private const val COMPOSER_STABLE_SAMPLES = 5
private const val COMPOSER_SAMPLE_MS = 500L

/**
 * 첨부 전에 작성창이 비어 있는지 확인한다. 제공사는 저장된 초안을 늦게 복원하므로(2027-01 Claude 관측)
 * 같은 상태가 이어질 때만 판단한다. 남은 것이 이 앱의 사본뿐이면 지우고, 사용자의 초안이면 false 다.
 */
internal suspend fun WebView.prepareFreshAIBIComposer(
    provider: DirectAIProvider,
    onCleared: () -> Unit = {}
): Boolean {
    val deadline = SystemClock.elapsedRealtime() + 20_000L
    var previous: ExternalAIScripts.ComposerState? = null
    var stable = 0
    while (SystemClock.elapsedRealtime() < deadline) {
        val state = ExternalAIScripts.parseComposerState(
            evaluateForAIBI(ExternalAIScripts.composerStateScript(provider))
        )
        stable = if (state.ready && state == previous) stable + 1 else 0
        previous = state
        if (stable >= COMPOSER_STABLE_SAMPLES) {
            if (state.count == 0 && state.own == 0) return true
            if (state.own == 0 || state.count > state.own || !state.ownText) return false
            if (evaluateForAIBI(ExternalAIScripts.removeOwnAttachmentScript(provider)) != "true") return false
            onCleared()
            stable = 0
        }
        delay(COMPOSER_SAMPLE_MS)
    }
    // 입력창이 끝내 없으면(로그인 화면 등) 기존 입력 단계가 실패를 알린다.
    val last = previous ?: return true
    return last.count == 0 && last.own == 0
}

/** 사용자가 화면에서 직접 정리하거나 첨부할 때까지 기다린다. 앱은 여기서 파일을 올리지 않는다. */
internal suspend fun WebView.awaitAIBIComposer(
    provider: DirectAIProvider,
    accept: (ExternalAIScripts.ComposerState) -> Boolean
) {
    var previous: ExternalAIScripts.ComposerState? = null
    var stable = 0
    while (true) {
        currentCoroutineContext().ensureActive()
        val state = ExternalAIScripts.parseComposerState(
            evaluateForAIBI(ExternalAIScripts.composerStateScript(provider))
        )
        stable = if (state.ready && state == previous) stable + 1 else 0
        previous = state
        if (stable >= COMPOSER_STABLE_SAMPLES && accept(state)) return
        delay(COMPOSER_SAMPLE_MS)
    }
}

internal suspend fun WebView.drainAIBIDiagnostics(
    provider: DirectAIProvider,
    store: ExternalAIDiagnosticsStore,
    runID: java.util.UUID
) {
    if (!ExternalAISecurityPolicy.canInjectScript(url, provider)) return
    ExternalAIScripts.parseDiagnosticEvents(evaluateForAIBI(ExternalAIScripts.drainDiagnosticsScript(provider)))
        .forEach { (stage, metrics) -> store.record(runID, stage, metrics) }
}

internal suspend fun WebView.evaluateForAIBI(script: String): String? =
    suspendCancellableCoroutine { continuation ->
        if (!continuation.isActive) return@suspendCancellableCoroutine
        evaluateJavascript(script) { result ->
            if (continuation.isActive) continuation.resume(result)
        }
    }

private suspend fun WebView.openAttachmentChooserWithTrustedTouch(
    provider: DirectAIProvider
): Boolean {
    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
        ?.hideSoftInputFromWindow(windowToken, 0)
    requestFocusFromTouch()
    delay(350L)
    var menuPoint = ExternalAIScripts.parseSubmitPoint(
        evaluateForAIBI(ExternalAIScripts.attachmentMenuActionTargetScript(provider))
    )
    if (menuPoint == null) {
        val triggerPoint = ExternalAIScripts.parseSubmitPoint(
            evaluateForAIBI(ExternalAIScripts.attachmentTriggerTargetScript(provider))
        ) ?: return false
        dispatchTrustedTap(triggerPoint)
        // Give Gemini's animated sheet uninterrupted render windows. Rapid JS polling can
        // keep its portal from laying out until polling stops on some Samsung builds.
        val menuDiscoveryAttempts = when (provider) {
            DirectAIProvider.GEMINI -> 5
            DirectAIProvider.OPEN_AI -> 8
            else -> 6
        }
        for (attempt in 0 until menuDiscoveryAttempts) {
            delay(
                when (provider) {
                    DirectAIProvider.GEMINI -> 1_000L
                    DirectAIProvider.OPEN_AI -> 500L
                    else -> 150L
                }
            )
            menuPoint = ExternalAIScripts.parseSubmitPoint(
                evaluateForAIBI(ExternalAIScripts.attachmentMenuActionTargetScript(provider))
            )
            if (menuPoint != null) {
                Log.d("AIBIMenuTarget", "provider=${provider.name} attempt=${attempt + 1}")
                break
            }
        }
        // A direct file trigger has already invoked WebChromeClient when no nested menu appears.
        if (menuPoint == null) {
            Log.d("AIBIMenuTarget", "provider=${provider.name} not-found attempts=$menuDiscoveryAttempts")
            return true
        }
    }
    dispatchTrustedTap(menuPoint)
    return true
}

private suspend fun WebView.dispatchTrustedTap(point: Pair<Float, Float>) {
    currentCoroutineContext().ensureActive()
    val x = point.first * width
    val y = point.second * height
    val downTime = SystemClock.uptimeMillis()
    val downConsumed = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0).let {
        it.source = InputDevice.SOURCE_TOUCHSCREEN
        val consumed = dispatchTouchEvent(it)
        it.recycle()
        consumed
    }
    try {
        delay(80L)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, x, y, 0).also {
            dispatchTouchEvent(it)
            it.recycle()
        }
        throw cancelled
    }
    val upConsumed = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0).let {
        it.source = InputDevice.SOURCE_TOUCHSCREEN
        val consumed = dispatchTouchEvent(it)
        it.recycle()
        consumed
    }
    Log.d("AIBITrustedTouch", "x=${point.first} y=${point.second} down=$downConsumed up=$upConsumed")
}

// Diagnostics category only; the URL, host and path are never stored. 0 unparseable, 1 about:blank,
// 2 non-https scheme, 3 provider script origin, 4 provider/login auth origin, 5 shared CDN/challenge host,
// 6 other https host (outside the allowlist).
private fun navigationCategory(url: String?, provider: DirectAIProvider): Int {
    if (url.isNullOrBlank()) return 0
    if (url == "about:blank") return 1
    val scheme = runCatching { java.net.URI(url).scheme }.getOrNull()?.lowercase() ?: return 0
    if (scheme != "https") return 2
    return when {
        ExternalAISecurityPolicy.canInjectScript(url, provider) -> 3
        ExternalAISecurityPolicy.isAuthOrigin(url, provider) -> 4
        ExternalAISecurityPolicy.isAllowedUrl(url, provider) -> 5
        else -> 6
    }
}

private fun statusSubtitleText(
    mode: ExternalAISurfaceMode,
    provider: DirectAIProvider,
    detectedErrorMessage: String?,
    hasImportedAnswer: Boolean,
    isGenerating: Boolean,
    hasSubmittedPrompt: Boolean,
    latestAnswer: String,
    isPageReady: Boolean,
    hasFilledPrompt: Boolean,
    submitFailed: Boolean,
    isAutoFilling: Boolean,
    fillFailed: Boolean,
    elapsedSeconds: Long,
    timeoutSeconds: Long = ExternalAITimerFormatter.GENERATION_TIMEOUT_SECONDS
): String {
    if (mode.isLogin) return if (provider == DirectAIProvider.OPEN_AI) "공식 웹사이트" else "공식 로그인 페이지"
    if (detectedErrorMessage != null) return detectedErrorMessage
    if (hasImportedAnswer) return "답변을 가져왔어요"
    if (isGenerating || hasSubmittedPrompt) {
        return ExternalAITimerFormatter.formatWaitingStatus(elapsedSeconds, timeoutSeconds)
    }
    if (latestAnswer.isNotBlank()) return "답변이 끝나가는 중이에요…"
    if (!isPageReady) return "페이지를 불러오는 중…"
    if (hasFilledPrompt) {
        if (submitFailed) return "자동 전송 실패 · 보내기 버튼을 눌러 주세요"
        return "자동으로 보내는 중…"
    }
    if (isAutoFilling) return "입력창에 자동으로 채우는 중…"
    if (fillFailed) return "채우기 실패 · ⋯ 메뉴에서 다시 넣기나 문구 복사를 써 주세요"
    return "입력창을 기다리는 중…"
}

@Composable
private fun ActionButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    testTag: String,
    appearance: AppAppearance,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .background(BrandTheme.accent.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = BrandTheme.accent, modifier = Modifier.size(14.dp))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = BrandTheme.accent)
    }
}

internal suspend fun WebView.captureExternalAIImage(
    provider: DirectAIProvider,
    expectedImageUrl: String? = null
): ByteArray? {
    val raw = evaluateForAIBI(ExternalAIScripts.extractStableImageScript(provider, expectedImageUrl))
    val target = ExternalAIScripts.parseStableImageCaptureResult(raw)
    if (!target.found) return null

    decodeExternalAIImage(target.dataUrl)?.let { return it }

    if (target.left < 0f || target.top < 0f || target.width <= 0f || target.height <= 0f ||
        target.left + target.width > 1f || target.top + target.height > 1f
    ) {
        return null
    }
    delay(150L)

    val cropped = withContext(Dispatchers.Main) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return@withContext null
        val full = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull()
            ?: return@withContext null
        var crop: Bitmap? = null
        try {
            val canvas = android.graphics.Canvas(full)
            draw(canvas)
            val left = (target.left * w).toInt()
            val top = (target.top * h).toInt()
            val cropW = (target.width * w).toInt()
            val cropH = (target.height * h).toInt()
            if (left < 0 || top < 0 || cropW <= 1 || cropH <= 1 || left + cropW > w || top + cropH > h) {
                return@withContext null
            }
            crop = Bitmap.createBitmap(full, left, top, cropW, cropH)
            crop
        } finally {
            if (crop !== full) {
                full.recycle()
            }
        }
    } ?: return null

    return withContext(Dispatchers.IO) {
        try {
            val maxDim = 1080
            val finalBitmap = if (maxOf(cropped.width, cropped.height) > maxDim) {
                val scale = maxDim.toFloat() / maxOf(cropped.width, cropped.height)
                val sw = (cropped.width * scale).toInt().coerceAtLeast(1)
                val sh = (cropped.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(cropped, sw, sh, true).also {
                    if (it !== cropped) cropped.recycle()
                }
            } else {
                cropped
            }
            try {
                java.io.ByteArrayOutputStream().use { out ->
                    if (finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        out.toByteArray().takeIf { it.isNotEmpty() && it.size <= 10 * 1024 * 1024 }
                    } else null
                }
            } finally {
                finalBitmap.recycle()
            }
        } catch (_: Throwable) {
            cropped.recycle()
            null
        }
    }
}

internal suspend fun decodeExternalAIImage(dataUrl: String?): ByteArray? = withContext(Dispatchers.IO) {
    if (!dataUrl.isNullOrBlank() && dataUrl.startsWith("data:image/")) {
        val commaIdx = dataUrl.indexOf(',')
        if (commaIdx > 0 && commaIdx + 1 < dataUrl.length) {
            val bytes = runCatching {
                android.util.Base64.decode(dataUrl.substring(commaIdx + 1), android.util.Base64.DEFAULT)
            }.getOrNull()
            if (bytes != null && bytes.isNotEmpty() && bytes.size <= 10 * 1024 * 1024) return@withContext bytes
        }
    }
    null
}
