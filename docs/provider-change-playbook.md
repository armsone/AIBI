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
