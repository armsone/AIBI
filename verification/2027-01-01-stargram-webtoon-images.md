# 2027-01-01 Stargram 웹툰 이미지·사진 첨부·취소 최종 기록 (AIBI 0.6.0)

시간·개수·단계만 기록한다. 계정, 입력 글, 생성 답변, 사진, 토큰은 옮기지 않았다. 실기기 수치는 앱 담당자의 확인 결과이며, 이 기록 작업에서는 기기를 조작하지 않았다.

## 최종 설치본

- iPhone: Stargram 2.8.4 (202701012331)
- Android(Galaxy TriFold): Stargram-Android 2.8.4 (439254)

## 수정 내용

| 플랫폼 | 문제 | 수정 |
| --- | --- | --- |
| iPhone·Android | ChatGPT 생성 이미지가 답변 글 요소 밖에 있어 누락 | 전송 전에 없던 응답 영역의 큰 이미지를 선택 |
| Android | Gemini 이미지 블록의 버튼 문구가 답변 글에 섞일 수 있음 | 글을 읽기 전에 화면 조작 요소 제외 |
| Android | Claude 사진 첨부 실패·중복 | 파일 입력 직접 사용, 미리보기 선택자 갱신, 첨부 전 작성창 확인 |
| Android | 화면을 닫은 뒤 다시 전송 | 닫기를 작업 취소로 처리(호스트 코드) |
| iPhone | Claude 전송 확인 실패 | 넓은 `fieldset button` 전송 선택자 제거. 잘못 눌린 버튼이 무엇인지는 확인하지 않음 |
| iPhone·Android | 전송·결과 판정 | 공통 `aibiGate` 적용(0.6.0, 별도 작업) |

Android Claude 전송 선택자 목록에는 `fieldset button[type='button']`이 남아 있다. Android는 보내기 의미가 확인된 버튼만 후보로 삼으므로 위 iPhone 수정과 구현이 다르다.

## 실기기 결과

### iPhone

| 설치본 | ChatGPT | Gemini | Claude |
| --- | --- | --- | --- |
| 2.8.3 (202701012330), XCUITest | 43초, 글+이미지 | 60초, 글+이미지 | 22초, 글+이미지 |
| 2.8.4 (202701012331), 새 XCUITest | 43초, 169자, 글 요소 밖의 웹툰 이미지 | 61초, 184자, 웹툰 이미지 | 23초, 123자, 앱이 그린 일러스트 |

2.8.4는 제공사별로 한 번씩 전송했고, 초기화 뒤 작성 화면이 비어 있었다.

### Galaxy TriFold, 2.8.4 (439254)

| 항목 | 결과 |
| --- | --- |
| 웹툰: ChatGPT / Gemini | 36초 / 30초, 이미지+제목+본문 |
| 사진 1장: ChatGPT / Gemini / Claude | 23초 / 16초 / 18초, 본문 |
| 전송 전 취소 | 30초 관찰, 전송 없음 |
| 전송 후 취소 | 45초 관찰, 다시 연 뒤에도 결과 반영 없음 |
| 화면 닫기 | 60초 관찰, 입력 글 유지, 재시작 없음 |

이전 확인에서 남았던 자체 시험 첨부(파란 원)는 정리했고, 클립보드에 남긴 변경은 없다.

별도 사항: 설정 화면을 조작하던 중 의도하지 않은 ChatGPT 시험 전송이 한 번 더 있었다. 자동 재시도는 아니다. 제공사 쪽 시험 대화는 삭제하지 않았다.

## 배포본·메타데이터 대조

- `python3 -B tools/aibi_sync.py check imanager`: iPhone 3개, Android 13개 파일 모두 `current`.
- 배포본, 두 앱의 현재 소스, 두 `.aibi-lock.json`(0.6.0)의 SHA-256이 일치한다. 앱 소스의 버전·빌드 값은 위 설치본과 같다.
- 설치된 AIBI 스킬의 `SKILL.md`와 assets 9개는 프로젝트 원본과 바이트가 같다.
- 호스트 전용(배포 목록 밖): Android `ComposerViewModel`·`ComposerScreen`·`StoryIllustration`, iPhone `QAUserStateGuard`. iPhone 배포본의 브라우저 파일은 `QAUserStateGuard`가 있어야 빌드된다.

## 소스 검사

- `python3 -B -m unittest discover -s tests`: 36개 통과.
- `node tests/gate.test.js`: 27개 판정 통과.
- `node tests/gate-integration.test.js`: 통합 경로 5곳, 실패 0. 합성 상태 검사이며 실제 제공사 화면을 확인하는 검사는 아니다.
- Android 단위 검사: 설치본 확인 때 담당자 기록은 97개 중 95개 통과(기존 문자열 검사 2건 실패). 이 기록 작업에서는 다시 실행하지 않았다. 이후 Android 담당자가 낡은 시험 기대값 2건을 고쳐 단일 전송과 정확한 묶음 수를 강제하게 했고, 영향받은 `ExternalAIParityTest`만 다시 실행해 36개 통과, 건너뜀·실패·오류 0임을 XML로 확인했다. 97개 전체는 다시 실행하지 않았다.

## HanTool (호스트 전용, AIBI 배포 대상 아님)

HanTool 1.86.16 (202701012219) 설치본에서 Google 번역이 중국어·프랑스어를 포함한 예제 6/6, 새 요청 6/6, 재시작 뒤 6/6이었다. DeepL은 새 요청 6/6과 2/2였고 임시 동의는 원래대로 돌렸다. 원인은 묶음 표식 줄이 합쳐져 항목이 빠지는 HanTool 코드였다. 처음 본 원문 변경 오류는 재현되지 않아 예방 수정만 했다. 옛 MailTranslator 프로필에는 옮기지 않았다. 시험한 버전은 1.86.16이다. 이후 다른 작업에서 나온 1.86.19는 같은 번역 소스를 유지했으며, 여기서 다시 시험하지 않았다.
