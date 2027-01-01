# Provider Change Playbook

AI 제공자의 DOM과 출력 방식은 계약이 아닙니다. 변화는 예외가 아니라 정상 운영 조건으로 취급합니다.

## 변화에 강한 구조

각 제공자는 독립 어댑터로 다음 정보를 가집니다.

- 공식 실행·로그인 origin
- 인증됨/로그인 필요/보안 확인의 양성 표식
- 입력 후보와 편집기 종류
- 전송 후보와 native interaction 대안
- assistant 결과 후보, stable node key, 생성 중·완료·오류 표식
- 결과 정리 규칙과 provider-specific fixture

공통 상태 기계, 보안 정책, 안정화 reducer, host sink는 제공자 어댑터와 분리합니다.

## 즉시 적응 절차

1. 실패 단계와 익명 진단값을 확인합니다. 원문 프롬프트·답변·세션 정보는 수집하지 않습니다.
2. 사용자 동의 아래 보이는 브라우저에서 현재 화면의 의미 구조를 관찰합니다.
3. 정상·로그아웃·생성 중·완료·오류 상태의 최소 DOM fixture를 개인정보 제거 후 저장합니다.
4. 기존 selector를 지우기 전에 새 후보를 앞에 추가하고, 오래된 후보는 회귀 fixture가 통과하는 동안 유지합니다.
5. 입력, 전송 확인, 동일 노드 스트리밍, 새 노드 스트리밍, 숨은 spinner, 오류 추출을 provider fixture로 검사합니다.
   이미지 provider는 추가로 1장·8장·20장·상한 초과·비다중 파일 입력·부분 미리보기 상태를 개인정보 없는 fixture로 검사합니다.
6. Apple과 Android의 공통 런타임 결과가 같은지 확인합니다.
7. 실제 로그인 세션이 있는 기기에서 숨김·보이기 모드를 각각 1회 끝까지 확인합니다.
8. 해결 원인과 새 fixture를 이 프로젝트와 AIBI 스킬에 함께 반영합니다.
9. `aibi-version.json`을 올리고 영향받는 host distribution을 갱신한 뒤 `tools/aibi_sync.py apply <consumer>`로 등록 앱에 설치합니다. 체크섬 충돌은 덮어쓰지 않고 앱별로 조정합니다.

## 자동 회귀 게이트

- selector 후보는 순서가 있는 목록이며, 어느 후보가 적중했는지 기록합니다.
- 일정 기간 0회 적중한 구형 selector만 별도 변경에서 제거합니다.
- 제공자 변경으로 수동 fallback 비율이 급증하면 adapter drift로 표시합니다.
- 결과가 빈 값, 이전 대화 값, 중간 스트리밍 값이면 성공으로 처리하지 않습니다.

## 로그인 루프 및 인증 상태 고착 대응 절차 (0.5.7)

제공사 인증 페이지(예: ChatGPT `auth.openai.com`)와 공식 홈 간의 리다이렉트 루프 또는 세션 쿠키 불일치로 인한 반복 로그인 요구 발생 시 다음 원칙을 준수합니다.

1. **원인 규명 한계 인정**: 원인이 되는 정확한 개별 쿠키나 서버 세션 상태를 단정하지 않으며, 임의 추측을 성공으로 간주하지 않습니다.
2. **범위 한정 만료(Scoped Expiration)**:
   - 전체 웹뷰 세션 초기화(`removeAllCookies()`, `deleteAllData()`)나 앱 데이터 초기화를 절대 실행하지 않습니다.
   - 영향받는 제공사의 공식 소유 origin(`chatgpt.com`, `auth.openai.com`, `auth0.openai.com`)으로만 쿠키 만료 대상을 엄격히 제한합니다.
   - Google 계정이나 타 AI 제공사(Gemini, Claude)의 세션을 보존합니다.
3. **사용자 확인 필수**:
   - 일반 첫 로그인, 챌린지(Cloudflare/Arkose), 게스트 홈 화면, UNKNOWN 상태에서는 절대 자동 쿠키 삭제나 자동 클릭을 실행하지 않습니다.
   - 최소 2회 이상의 인증 왕복 실패(두 번의 인증 origin 복귀)가 감지되었을 때만 에러 배너를 노출합니다(타이머/지연 감지 아님).
   - 네이티브 확인 대화상자를 통해 사용자에게 ChatGPT 로그인 정보만 초기화됨을 명확히 알리고, 명시적 동의 시에만 직렬화된 초기화를 수행합니다.
4. **재진입 및 진단 보존**:
   - 초기화 후에는 `LOAD_NO_CACHE`로 1회 공식 루트 URL을 다시 로드합니다.
   - 쿠키 명칭 및 값은 메모리에서만 파싱하고 일체 저장·로깅하지 않으며, 고정 코드 단계(`auth_loop_detected`, `auth_recovery_started`, `auth_recovery_completed`, `auth_recovery_failed`)와 정수 지표만 개인정보 보호 진단 저장소에 남깁니다.

## 공통 게이트(`aibiGate`) 통합 점검 (0.6.0)

### 범위

원본은 `packages/runtime/aibi-gate.js`이며, 전송(`send`)과 결과(`result`) 상태를 받아 `send`·`accept`·`wait`·`block`을 돌려주는 판정 함수입니다. 상태 수집, 취소, 작업 세대, 결과 안정화, 결과 검증, 1회 반영은 host가 책임집니다.

통합 경로는 5개이며, 각각 `AIBI_GATE_BEGIN`/`END` 사이에 원본과 같은 사본을 두고 운영 코드에서 `send`와 `result`를 모두 호출해야 합니다.

- `packages/runtime/aibi-browser-runtime.js`
- `../HanTool/Resources/aibi-browser-runtime.js`
- `../HanTool/BrowserModule/Sources/AssistantWebSession.swift`
- `../Stargram/iManagerAI/Features/Composer/ExternalAIBrowserView.swift`
- `../Stargram-Android/app/src/main/java/com/armsone/imanagerai/ui/externalai/ExternalAIScripts.kt`

### 사용법

```sh
node tests/gate.test.js                              # 판정 함수
node tests/gate-integration.test.js --portable       # AIBI portable runtime만
node tests/gate-integration.test.js                  # 5개 경로
node tests/gate-integration.test.js --installed-mac  # 5개 경로 + 설치된 HanTool.app
```

- 전체 모드는 `../HanTool`, `../Stargram`, `../Stargram-Android` checkout이 필요합니다.
- `../Stargram/StargramQA/Tests/StargramQATests.swift`에 `testAIBIGateOffline`이 있으면 그 안의 사본도 원본과 비교합니다. 없으면 `SKIP`이며 통과 증거가 아닙니다.
- Swift·Kotlin은 게이트를 호출하는 내장 script 문자열이 게이트 상수를 호출보다 먼저 보간하는지 확인합니다.
- HanTool `Resources` runtime은 가짜 composer에서 실행해 JS 참조 오류를 확인합니다.
- `--installed-mac`은 `/Applications/HanTool.app/Contents/Resources`의 `aibi-browser-runtime.js`와 `aibi-providers.json`이 `../HanTool/Resources`와 바이트 단위로 같은지 비교하고, 설치된 runtime을 같은 가짜 DOM에서 실행합니다.

### 사본 동기화 (`tools/gate_sync.py`)

```sh
python3 tools/gate_sync.py                                     # 점검(기본값, --check와 같음). 쓰지 않음
python3 tools/gate_sync.py --apply --from-sha256 <이전 해시>   # OUTDATED 사본만 원본으로 교체
python3 -B -m unittest discover -s tests -p test_gate_sync.py  # 임시 합성 문자열로 도구 자체 검사
```

- 대상은 코드에 고정되어 있고 CLI로 경로를 받지 않습니다. 위 통합 경로 5개에 더해 `profiles/imanager/distribution/ios/ExternalAIBrowserView.swift`, `profiles/imanager/distribution/android/ExternalAIScripts.kt`, `profiles/mailtranslator/distribution/macos/aibi-browser-runtime.js`, 선택 대상인 `../Stargram/StargramQA/Tests/StargramQATests.swift`를 봅니다.
- 선택 대상은 파일이 없거나 게이트를 전혀 언급하지 않을 때만 `SKIP`입니다. 이 파일은 직접 호출 대신 `objectForKeyedSubscript("aibiGate")` 조회도 인정합니다.
- 해시는 marker 사이 블록에서 줄바꿈 형식, 줄 끝 공백, 앞뒤 빈 줄, 공통 들여쓰기를 정규화한 SHA-256입니다. 점검 출력의 `sha256=` 값을 사용하며, `OUTDATED` 블록의 내용을 먼저 확인합니다.
- 종료 코드 `0`은 모두 통과, `1`은 대상 오류·불일치 또는 적용 거부, `2`는 인자 또는 원본 파일 오류입니다.
- 대상 하나라도 파일 누락(선택 대상 제외), marker 누락·중복·비단독 행, 함수 정의가 marker 안 정확히 1개가 아님, marker 밖 호출 없음, symlink·hardlink이거나 이전 해시가 아닌 불일치이면 아무것도 쓰지 않습니다.
- marker 행은 그대로 두고 그 사이 줄만 바꾸며, 들여쓰기, LF/CRLF, 파일 모드를 유지합니다. 교체 직전에 파일 전체 바이트를 다시 비교합니다.
- 여러 파일의 교체는 하나의 transaction이 아닙니다. 교체 도중 실패하면 `UPDATED`로 표시된 파일만 바뀐 상태이므로 다시 점검합니다.
- 주석 제거와 호출 확인은 source 텍스트 검사입니다. 동작·보간 순서·`send`/`result` 호출 확인은 `tests/gate-integration.test.js`로 합니다.

### 한계

- 합성 불리언과 가짜 DOM만 사용합니다. 실제 제공사 화면, 로그인, 전송, 결과 추출, 기기 동작을 증명하지 않습니다.
- Swift·Kotlin 검사는 source 텍스트 검사입니다. 컴파일하거나 문자열 확장 후의 JavaScript를 실행하지 않습니다.
- `send`·`result` 호출이 있다는 것만으로 차단이 보장되지 않습니다. 넘기지 않거나 고정값으로 넘긴 입력은 게이트가 판단할 수 없습니다.
- HanTool runtime의 전송 직전 호출은 로그인·보안 확인·staged 첨부 batch를 다시 읽지 않습니다(source 확인). 따라서 HanTool runtime에는 이 세 검사를 실행하지 않으며, native host의 처리도 이 점검의 범위 밖입니다.
- `--installed-mac`은 위 두 파일만 봅니다. 설치 앱의 native 코드가 현재 source와 같은지, 앱이 실제로 동작하는지는 확인하지 않습니다.

### 전파 전에 필요한 host별 증거

distribution snapshot, lock 파일, 설치 skill에 반영하기 전에 host마다 다음을 남깁니다.

1. 해당 host의 현재 원본에 대한 점검 결과. `SKIP`과 미실행 항목은 그대로 적습니다.
2. host 자체 빌드와 자동 검사 결과. native 문자열 확장 후의 JavaScript가 설치되는지 포함합니다.
3. 게이트가 읽지 않는 입력(취소, 작업 세대, 로그인·보안 확인, 첨부 수, 1회 반영)을 host가 처리하는 source 위치.
4. 설치 앱 또는 실제 기기에서 합성 입력으로 확인한 전송·결과 반영. 하지 않았으면 미확인으로 적습니다.
5. 앱 버전, AIBI 버전, 날짜, 검증 수준을 `verification/`에 기록합니다.

한 host의 통과를 다른 host의 증거로 쓰지 않습니다. 증거가 확인된 host 원본만 snapshot으로 복사하며, snapshot으로 더 새로운 host 코드를 덮어쓰지 않습니다.

## 2026-11-10: HTT에서 관찰한 ChatGPT·Perplexity 입력·본문 변화

재사용 가능한 관찰 기록이며 host 제품 계약이 아닙니다.

1. ChatGPT
   - 현재 새 composer는 `[data-composer-body] [data-composer-markdown][contenteditable="true"][role="textbox"]`입니다. 관찰한 새 DOM에는 legacy `#prompt-textarea`가 없었고, 기존 selector는 호환용으로 유지했습니다.
   - 짧은 user 본문은 `[data-markdown-text-tone="user-message"]`, assistant 본문은 `[data-markdown-text-style="assistant-message"]`입니다.
   - 긴 일반 user 본문은 `[data-user-message-bubble="true"] [data-search-result-target] .whitespace-pre-wrap` 안에서 관찰되었습니다. tone 표식만 사용하면 자체 receipt를 놓칩니다. 후보는 union으로 모으고 중첩 중복을 제거한 뒤 DOM 순서로 처리합니다.
   - script로 직렬화된 message에도 marker가 있었습니다. 전체 본문·SCRIPT 검색이나 AI 답변을 전달 증거로 쓰지 않습니다.
2. Perplexity
   - 실제 Lexical 편집기는 `.composer-editable[data-lexical-editor="true"][role="textbox"][contenteditable="true"]`입니다.
   - user 본문은 `[data-message-bubble="right"] [data-renderer="lm"]`, assistant 최종 본문은 `[data-workflow-final-text] [data-renderer="lm"]`입니다.
   - 전송 control은 정확한 aria-label `제출`, `type=button`, form 없음입니다. provider 양성 확인은 해당 composer 범위로 한정하며, 무관한 Pro 안내의 `type=submit` 버튼은 Send가 아닙니다.
   - canonical/session/UUID URL은 기존 stable URL 정책과 호환됩니다.
   - 입력 쓰기: 실제 public DOM 3종 비교(제출 0건)에서 여러 줄 본문을 `execCommand insertText`로만 넣으면 889→862로 줄바꿈 27개가 제거되었습니다. 본문을 한 줄(889)로 정규화해 `execCommand` native event만 쓰면(추가 `InputEvent`/`change` 없음) settled 889, marker 1이었습니다. 같은 한 줄 889에 명시적 composed `InputEvent(data=text)`와 `change`를 더하면 settled 1778, payload/marker 2회로 중복되었습니다.
   - 따라서 Perplexity Lexical은 native `execCommand`만으로 이미 model에 반영되며 `InputEvent`를 더하면 중복됩니다. 최종 writer는 정규화한 본문 1회 insert와 추가 dispatch 없음이며, Range·1500ms 상한·동일 proof·touch guard는 유지합니다. Gemini Quill은 별도의 추가 `InputEvent`가 필요한 반대 의미이므로 공통 이벤트를 일괄 적용하거나 다른 runtime에 동기화하지 않습니다.
3. 같은 소유 control의 clear는 비동기로 적용될 수 있습니다.
   - 최대 1500ms MutationObserver로 기다리며, 동일 editor/doc/url/first user/sid와 clear 직후의 trusted activity generation이 유지되는지 확인합니다. 그 뒤 새 사용자 입력·클릭으로 generation이 변하면 성공 처리하지 않습니다.
   - clear는 한 번만 수행하고 clear 전 raw 값이 변하지 않았을 때만 인정합니다. 검증된 빈 상태일 때만 touched/present를 reset합니다.
   - 새 draft, stale, timeout은 상태를 유지합니다. clear 재시도나 receipt 약화는 없습니다.
4. 증거 수준
   - HTT 1.22.1 초기 설치본에서 실제 handoff, public page, report 저장·표시, ChatGPT 동일 대화 reply가 확인되었습니다.
   - ChatGPT receipt 일반 본문 수정과 Perplexity 비동기 ack는 현재 source에 반영되었고 11개 소형 상태 assert가 통과했습니다. 최종 설치본 재실행은 TM 확인 대기 중입니다.
   - 이전 11개 소형 상태 assert의 범위는 바뀌지 않았으며, 새 Lexical 이벤트 횟수가 기존 9개 helper case로 검증되었다고 주장하지 않습니다.
   - ChatGPT 일반 본문 receipt는 이전에 불확실했으나 실제 재선택에서 재전송 없이 확인되어 정정합니다. 현재 최종 Perplexity native input 설치본의 UI 검증은 TM 확인 대기 중입니다.
   - 모든 provider와 다른 앱은 검증되지 않았습니다.
