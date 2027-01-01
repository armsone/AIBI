// 설치된 HanTool AIBI browser runtime의 offline macOS WKWebView smoke test.
//   swift tests/installed_mac_webkit.swift
// 종료 코드: 0 성공, 1 검사 실패, 2 전체 timeout.
//
// 한계:
// - 손으로 만든 synthetic DOM만 사용한다. 실제 ChatGPT/Gemini/Claude 페이지에서 selector가
//   맞는지, 로그인 상태나 실제 전송이 동작하는지는 증명하지 않는다.
// - prompt를 넣지 않으므로(injectPrompt 미호출) submitPrompt 거부는 disabled/login/challenge
//   때문이라고 단정할 수 없다. 버튼 상태 감지는 drainDiagnostics 값으로 따로 확인한다.
// - login/challenge는 감지 API만 확인한다. 전송 직전 차단은 검사하지 않는다.
// - HanTool의 native host 코드(Swift)는 실행하지 않는다. runtime JS와 provider JSON만 실행한다.

import AppKit
import WebKit

let resources = "/Applications/HanTool.app/Contents/Resources"

DispatchQueue.global().asyncAfter(deadline: .now() + 60) {
    print("FAIL watchdog_timeout")
    exit(2)
}

func abortRun(_ label: String) -> Never {
    print("FAIL \(label)")
    exit(1)
}

final class Guard: NSObject, WKNavigationDelegate {
    var loaded = false
    var blockedNavigation = false
    var processTerminated = false

    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        if action.request.url?.absoluteString == "about:blank" {
            decisionHandler(.allow)
        } else {
            blockedNavigation = true
            decisionHandler(.cancel)
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { loaded = true }
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) { processTerminated = true }
}

let app = NSApplication.shared
app.setActivationPolicy(.prohibited)

let configuration = WKWebViewConfiguration()
configuration.websiteDataStore = .nonPersistent()
let frame = NSRect(x: 0, y: 0, width: 1024, height: 768)
let webView = WKWebView(frame: frame, configuration: configuration)
let navigation = Guard()
webView.navigationDelegate = navigation
// 화면에 올리지 않는 window. 실제 크기의 view 계층만 제공한다.
let window = NSWindow(contentRect: frame, styleMask: .borderless, backing: .buffered, defer: false)
window.contentView = webView

func wait(_ label: String, until done: () -> Bool) {
    let deadline = Date().addingTimeInterval(10)
    while !done() {
        if Date() > deadline || navigation.processTerminated { abortRun(label) }
        RunLoop.main.run(mode: .default, before: Date().addingTimeInterval(0.02))
    }
}

// JavaScript 오류 내용은 출력하지 않는다. 오류는 nil이 된다.
func evaluate(_ script: String) -> Any? {
    var finished = false
    var value: Any?
    webView.evaluateJavaScript(script) { result, error in
        value = error == nil ? result : nil
        finished = true
    }
    wait("evaluate_timeout") { finished }
    return value
}

var failures = 0
func check(_ label: String, _ passed: Bool) {
    if !passed { failures += 1 }
    print("\(passed ? "PASS" : "FAIL") \(label)")
}

// R = runtime, c = provider config, p = JSON.parse
func expect(_ label: String, _ body: String) {
    let script = """
    (() => {
      const R = window.__AIBI_RUNTIME__, c = window.__TEST_CONFIG__, p = JSON.parse;
      const refused = () => p(R.submitPrompt(c, 1)).code === 'SEND_NOT_READY' && window.__clicks === 0;
      const drain = () => p(R.drainDiagnostics(c)).data.events;
      const snapshot = events => events.filter(e => e.stage === 'bridge_snapshot').pop().metrics;
      const unsent = events => events.every(e => e.stage !== 'send_attempted');
      \(body)
    })() === true
    """
    check(label, (evaluate(script) as? Bool) == true)
}

guard let runtimeSource = try? String(contentsOfFile: "\(resources)/aibi-browser-runtime.js", encoding: .utf8),
      let providerData = try? Data(contentsOf: URL(fileURLWithPath: "\(resources)/aibi-providers.json")),
      let root = (try? JSONSerialization.jsonObject(with: providerData)) as? [String: Any],
      let providers = root["providers"] as? [String: Any]
else { abortRun("installed_resources_unreadable") }

func loadPage(_ body: String, providerJSON: String, label: String) {
    let html = """
    <!doctype html><html><head><meta charset="utf-8">
    <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
    <style>[contenteditable]{width:400px;min-height:40px}button,a,input,.box{display:inline-block;width:80px;height:30px}</style>
    </head><body>\(body)</body></html>
    """
    navigation.loaded = false
    webView.loadHTMLString(html, baseURL: nil)
    wait("\(label):load_timeout") { navigation.loaded }

    let setup = """
    window.__TEST_CONFIG__ = \(providerJSON);
    window.__clicks = 0;
    document.addEventListener('click', e => { window.__clicks += 1; e.preventDefault(); }, true);
    window.__AIBI_RUNTIME__ === undefined
    """
    guard (evaluate(setup) as? Bool) == true else { abortRun("\(label):page_setup") }
    guard (evaluate(runtimeSource + "\n;typeof window.__AIBI_RUNTIME__ === 'object'") as? Bool) == true
    else { abortRun("\(label):runtime_execution") }
}

struct Fixture {
    let id: String
    let editor: String
    let sendAttributes: String
    let login: String
    let challenge: String
}

// 각 값은 설치된 provider JSON의 selector 하나에 맞춘 synthetic control이다. src/href 요청은 없다.
let fixtures = [
    Fixture(id: "chatgpt",
            editor: "<div id='prompt-textarea' contenteditable='true'></div>",
            sendAttributes: "data-testid='send-button' aria-label='Send'",
            login: "<button type='button' data-testid='login-button'></button>",
            challenge: "<div id='challenge-form' class='box'></div>"),
    Fixture(id: "gemini",
            editor: "<div class='ql-editor' contenteditable='true'></div>",
            sendAttributes: "aria-label='Send'",
            login: "<a class='box' aria-label='Sign in'></a>",
            challenge: "<div class='g-recaptcha box'></div>"),
    Fixture(id: "claude",
            editor: "<div class='ProseMirror' contenteditable='true'></div>",
            sendAttributes: "aria-label='Send'",
            login: "<input type='email' name='email'>",
            challenge: "<div id='challenge-stage' class='box'></div>"),
]

let exported = [
    "drainDiagnostics", "getBaselineState", "checkReadiness", "prepareAttachmentInput",
    "openAttachmentPanel", "attachImages", "beginAttachmentBatch", "stageAttachment",
    "commitAttachmentBatch", "clearAttachmentBatch", "getAttachmentState", "injectPrompt",
    "verifyPromptInjected", "submitPrompt", "verifySubmission", "observeGeneration",
    "cleanOutput", "sanitizeError",
]

for fixture in fixtures {
    let id = fixture.id
    guard let provider = providers[id] as? [String: Any],
          let data = try? JSONSerialization.data(withJSONObject: provider),
          let json = String(data: data, encoding: .utf8)
    else { abortRun("\(id):provider_config_missing") }

    let composer = "<form>\(fixture.editor)<button id='send' type='button' disabled \(fixture.sendAttributes)></button></form>"

    loadPage("", providerJSON: json, label: "\(id)/empty")
    expect("\(id)/exported_interface",
           "return \(exported).every(name => typeof R[name] === 'function');")
    expect("\(id)/empty_not_ready_no_send", """
    const d = p(R.checkReadiness(c)).data;
    return d.isReady === false && d.reason === 'INPUT_NOT_FOUND' && refused() && unsent(drain());
    """)

    loadPage(fixture.login + composer, providerJSON: json, label: "\(id)/login")
    expect("\(id)/login_detected_no_send", """
    const d = p(R.checkReadiness(c)).data;
    return d.isReady === false && d.reason === 'AUTH_REQUIRED' &&
      p(R.getBaselineState(c)).data.isLoggedIn === false && refused() && unsent(drain());
    """)

    loadPage(fixture.challenge + composer, providerJSON: json, label: "\(id)/challenge")
    expect("\(id)/challenge_detected_no_send", """
    const d = p(R.checkReadiness(c)).data;
    return d.isReady === false && d.reason === 'SECURITY_CHALLENGE_PRESENTED' &&
      p(R.getBaselineState(c)).data.hasChallenge === true &&
      p(R.observeGeneration(c, 0)).data.phase === 'FALLBACK_REQUIRED' && refused() && unsent(drain());
    """)

    // 숨긴 login/challenge control은 감지되지 않아야 한다.
    let hidden = "<div style='display:none'>\(fixture.login)\(fixture.challenge)</div>"
    loadPage(hidden + composer, providerJSON: json, label: "\(id)/composer")
    expect("\(id)/composer_ready_hidden_indicators_ignored", """
    const d = p(R.checkReadiness(c)).data;
    return d.isReady === true && d.isContentEditable === true && d.hasExistingText === false;
    """)
    expect("\(id)/disabled_button_detected_no_send", """
    const events = drain(), s = snapshot(events);
    return s.composer_present === 1 && s.send_present === 1 && s.send_enabled === 0 &&
      refused() && unsent(events.concat(drain()));
    """)
    expect("\(id)/enabled_button_without_prompt_no_send", """
    document.getElementById('send').disabled = false;
    const events = drain(), s = snapshot(events);
    return s.send_present === 1 && s.send_enabled === 1 && s.prompt_length === 0 &&
      refused() && refused() && refused() && unsent(events.concat(drain()));
    """)
    // 대조군: 위의 click 0회가 counter 고장 때문이 아님을 test가 직접 눌러 확인한다.
    expect("\(id)/click_counter_control", """
    document.getElementById('send').click();
    return window.__clicks === 1;
    """)
}

check("no_navigation_beyond_local_html", !navigation.blockedNavigation)
print("installed HanTool WKWebView smoke: \(failures) failure(s)")
exit(failures == 0 ? 0 : 1)
