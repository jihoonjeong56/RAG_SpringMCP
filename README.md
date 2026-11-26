# RAG_SpringMCP

### spring boot와 spring ai 호환 테스트

```
gradlew.bat build -x test
```
## 프로젝트 개요
| 항목 | 내용 |
|---|---|
| 기간 | 2026.10 ~ 진행 중 |
| 형태 | 개인 프로젝트 |
| 상태 | 인덱싱과 검색 도구 구현 완료, 검색 품질 평가 준비 중 |

## 문제 정의
- Claude Desktop 등 사용량 한도가 있는 AI는 FileSystem MCP로 폴더와 파일을 통째로 읽으면 토큰이 빠르게 소진됨
- 대용량 공공데이터(엑셀, PDF)는 특히 부담이 큼

## 해결 방향
- 질문과 관련된 조각(chunk)만 검색해 반환하는 **RAG 방식 MCP 서버** 구현
- 임베딩과 검색을 **로컬(Ollama)** 에서 처리해 LLM 토큰 소비 없음
- Claude Desktop뿐 아니라 다른 AI·에이전트도 붙을 수 있도록 **HTTP(Streamable) 방식** 채택

## 기술 스택
| 구분 | 사용 기술 |
|---|---|
| 언어 / 빌드 | Java 21, Gradle |
| 프레임워크 | Spring Boot 4.1.2, Spring AI 2.0.1 |
| MCP | Spring AI MCP Server (WebMVC, Streamable HTTP) |
| 벡터 저장소 | PostgreSQL 16 + pgvector (Docker) |
| 임베딩 | Ollama `bge-m3` (1024차원, 로컬 CPU 실행) |
| 문서 파서 | Apache PDFBox (PDF), Apache POI (Excel) |
| 클라이언트 | Claude Desktop (mcp-remote 중계) -> UI 편의성 |

## 아키텍처
```
AI 클라이언트 (Claude Desktop 등)
        │  MCP (Streamable HTTP)
        ▼
Spring Boot MCP 서버 ── search / readRange 도구
        │
        ├─ Ollama (bge-m3) : 임베딩
        └─ PostgreSQL + pgvector : 벡터 검색

[인덱싱 흐름]
폴더 → 파일 읽기 (PDF / Excel) → 청킹 → 임베딩 → vector_store 저장
```
## 구조

```
com.example.ragmcp
├─ RagmcpApplication
├─ config      : 설정 (IngestProperties)
├─ tool        : AI에게 공개하는 MCP 도구 (PingTool, SearchTool, ReadRangeTool)
├─ reader      : 파일 읽기 (PdfReaderService, ExcelReaderService)
├─ chunk       : 텍스트 분할 (TextChunker)
├─ service     : 인덱싱 흐름 (IngestService)
└─ controller  : 인덱싱 시작·상태 확인용 관리 주소 (IngestController)
```

## MCP 도구

| 도구 | 설명 | 토큰 절감 장치 |
|---|---|---|
| `search` | 질문과 비슷한 조각을 검색해 파일명과 위치(PDF는 쪽, 엑셀은 시트·행)와 함께 반환 | 결과 최대 5개, 조각당 800자, 전체 3000자로 제한 |
| `readRange` | 검색 결과의 앞뒤 맥락이 필요할 때 지정한 위치만 추가로 읽음 | PDF 최대 5쪽, 엑셀 최대 100행, 전체 6000자로 제한 |
| `ping` | 연결 확인용 | - |

- 모델의 사용 흐름: `search`로 찾기 → 부족하면 `readRange`로 넓히기 → **파일 전체는 읽지 않음**

## 문서 처리 방식

| 형식 | 읽기 | 청킹 | 저장하는 메타데이터 |
|---|---|---|---|
| PDF | 페이지 단위로 텍스트 추출 | 페이지 글을 최대 글자 수 기준으로 분할 | 파일명, 경로, 페이지 번호, 조각 번호 |
| Excel (.xlsx) | 시트별 첫 내용 줄을 헤더로 사용 | 설정한 행 수(기본 20행)씩 묶고, 각 행을 `헤더: 값 \| 헤더: 값`으로 변환 | 파일명, 경로, 시트명, 시작·끝 행, 조각 번호 |

- 글자가 거의 없는 PDF 페이지는 스캔본으로 보고 건너뛰며, 로그로 표시
- 엑셀 수식 셀은 저장된 계산 결과값을 사용
- 엑셀 청크 앞에는 `[파일명 / 시트명 / 시작~끝행]`을 붙여 출처를 알 수 있게 함
- 같은 파일을 다시 인덱싱하면 기존 조각을 지우고 새로 넣어 중복이 쌓이지 않음
- 파일 하나가 실패해도 로그만 남기고 다음 파일로 진행

## 진행 과정
1. **환경 준비**: JDK 21 확인, 포터블 Ollama 서버에 임베딩 모델 `bge-m3` 설치
2. **프로젝트 설정**: Spring AI BOM 도입, 스타터 의존성 최신 이름으로 정리, Java 툴체인 21 통일
3. **MCP 연결 검증**: `ping` 도구를 구현하고 Claude Desktop에서 호출해 서버 시간 응답 확인
4. **벡터 DB 준비**: Docker Desktop 설치 후 pgvector 컨테이너 구성 (완료)
5. **인덱싱 구현**: PDF·엑셀 읽기와 청킹, 폴더 탐색, 임베딩, `vector_store` 저장 (완료)
6. **검색 도구 구현**: `search`, `readRange` 구현과 Claude Desktop에서 동작 확인 (완료)

## 실행 순서

1. Docker Desktop 실행 후 `ragdb` 컨테이너 시작
2. Ollama 서버 시작 (`start_ollama.bat`)
3. Spring Boot 실행 (`RagmcpApplication`)
4. Claude Desktop 실행 (Spring Boot 재시작 시 Claude Desktop도 다시 시작해야 연결됨)
        -> 실행 후 새 세션(채팅) 열어서 Ping 도구 호출 해보기 : MCP 연결 확인용

## 인덱싱 실행

서버가 켜진 상태에서 브라우저로 시작. 관리용 주소에는 인증이 없으므로 **로컬 전용**으로만 사용.

- 시작: `http://localhost:8080/admin/ingest/start`
- 진행 상황: `http://localhost:8080/admin/ingest/status`
- 저장된 조각 수는 `ragdb` 컨테이너의 Exec 탭에서 `psql`로 확인 가능

## 설정

- DB 비밀번호는 `ragmcp/.env`의 `DB_PASSWORD`로 관리하며, `.gitignore`에 포함.
- 인덱싱할 폴더, 청크 크기 등은 `application.yaml`의 `rag.ingest`에서 변경.

```
DB_PASSWORD=your_password
```

## 실측 결과

| 항목 | 값 |
|---|---|
| 인덱싱한 파일 | 2개 (엑셀 1, PDF 1), 실패 0 |
| 저장한 조각 | 400개 (엑셀 189, PDF 211) |
| 건너뛴 PDF 페이지 | 0 |
| 총 소요 시간 | 약 15분 17초 (CPU 임베딩) |
| 엑셀 처리 속도 | 189조각 622초 (조각당 약 3.3초) |

- 수동 확인: PDF에서 "PML error handling"을 검색했을 때 관련 설명이 있는 페이지가 상위에 나왔고, `readRange`로 지정한 페이지 범위를 정상적으로 읽음
- **정량적인 검색 품질 평가는 아직 하지 않음** (아래 로드맵 1단계)

## 트러블슈팅
| 문제 | 원인 | 해결 |
|---|---|---|
| 빌드 실패 | Spring AI 의존성에 버전 관리 없음, 구버전 스타터 이름 사용 | BOM 추가, 스타터 이름 교체 |
| 앱 시작 실패 (DataSource 오류) | JPA·pgvector가 DB 접속 정보를 요구하는데 DB 미구성 | 연결 테스트 단계에서는 DB 의존성을 분리, 이후 DB 구성 후 복구 |
| IntelliJ 실행 시 LinkageError | IDE 실행 JDK와 컴파일 JDK 불일치 의심 | Project SDK, Gradle JVM을 21로 통일 |
| Claude Desktop의 HTTP MCP 직접 연결 어려움 | 로컬 HTTP 서버 연결 제약 | `mcp-remote`로 중계 |
| Docker 실행 시 `WSL needs updating` | WSL 버전이 오래됨 | `wsl --update` 실행 |
| Claude Desktop에서 도구가 사라짐 | Spring 재시작으로 `mcp-remote` 연결이 끊김 | 서버 실행 후 Claude Desktop 완전 종료·재시작 |
| 인덱싱이 멈춘 것처럼 보임 | CPU 임베딩이라 파일 하나가 오래 걸림 | 진행 상황 주소와 DB 조각 수 증가를 확인해 정상 동작임을 판단 |

## 설계 포인트
- MCP 도구는 `search`, `readRange` 등 **최소한으로 구성**해 도구 정의 토큰도 절감
- top-k, 조각 길이, 총 글자 수 **상한을 서버에서 강제**
- 경로, 줄 번호 등 메타데이터 반환으로 필요한 범위만 추가 조회
- 변경분만 재임베딩하는 **증분 인덱싱** 예정
- 폴더, 확장자, 청크 크기를 `application.yaml`로 분리하고 코드에는 경로를 넣지 않음
- Ollama 실행 스크립트를 상대 경로로 작성해 PC가 바뀌어도 동작

## 로드맵

### 1. 검색 품질 평가 (최우선)
- 문서를 직접 보고 질문 20~30개와 정답 페이지를 만들고, 튜닝에 쓰지 않는 확인용 질문 10개를 따로 둠
- Python 스크립트로 `hit@1/3/5`, `MRR`을 측정하고, **현재 설정(1500자 청크, `bge-m3`)을 기준선**으로 기록
- 질문은 용어를 그대로 쓴 것, 같은 뜻을 다른 말로 바꾼 것, 여러 페이지를 봐야 하는 것을 섞음

### 2. 토큰·지연 시간 측정과 멀티 클라이언트 검증
- 무료 플랜으로 쓸 수 있는 클라이언트(예: Cherry Studio)를 같은 서버 주소에 연결
- 같은 질문을 "문서 전체를 넣을 때"와 "RAG를 쓸 때"로 나눠 입력 토큰과 정답 여부를 비교

### 3. 검색 개선
- 키워드 검색을 섞은 하이브리드, 재순위화, 메타데이터 필터를 한 번에 하나씩 적용하고 1단계 평가로 효과 확인

### 4. 운영 보강
- 바뀐 파일만 처리하는 증분 인덱싱, 질의 로그(검색 조각, 토큰, 지연 시간), 테스트, `docker-compose` 구성

### 5. 에이전트와 안전성
- `search`와 `readRange`를 여러 단계로 쓰는 흐름의 실패 처리, 문서 속 악성 지시문(간접 프롬프트 주입) 대응 실험

### 6. (선택) 파인튜닝
- 임베딩 모델 또는 작은 모델의 LoRA를 한 번 적용하고 1단계 평가로 전후 비교

## 진행 현황

- [x] 환경 구축 (JDK, Ollama, `bge-m3`, Docker, pgvector)
- [x] Spring AI MCP 서버 구성과 `ping` 도구로 Claude Desktop 연결 확인
- [x] DB 연결과 인덱싱 설정 (`application.yaml`, `IngestProperties`)
- [x] PDF 읽기와 청킹 코드 작성 (`PdfReaderService`, `TextChunker`)
- [x] 엑셀 읽기와 청킹 코드 작성 (`ExcelReaderService`)
- [x] 인덱싱 실행 흐름 (폴더 탐색, 임베딩, `vector_store` 저장)
- [x] MCP 도구 `search`, `readRange` 구현과 동작 확인
- [ ] 검색 품질 평가
- [ ] 토큰·지연 시간 측정과 다른 AI 클라이언트 연결 확인
- [ ] 검색 개선, 증분 인덱싱, 운영 보강

## 설계 메모

- 검색 결과는 상위 k개, 조각당 글자 수 상한을 서버에서 강제해 토큰 사용량을 제한.
- 청크마다 출처(파일명, 페이지 또는 시트·행 범위)를 메타데이터로 저장해, 필요한 부분만 추가로 읽을 수 있게 구성.
- 엑셀은 열 이름이 함께 들어간 문장으로 바꿔 저장해 검색 정확도를 향상.
- 계속 바뀌는 코드는 인덱싱하지 않고, 완성된 기능·설계 문서·트러블슈팅 기록처럼 **잘 바뀌지 않는 자료** 위주로 확장. 코드를 넣기 전에 증분 인덱싱이 먼저 필요함.

## 알려진 한계

- `.xlsx`만 지원하고 `.xls`는 지원하지 않음.
- 엑셀 병합 셀은 첫 칸에만 값이 있어, 나머지 칸은 빈 값으로 읽음.
- 스캔본 PDF는 OCR 없이 생략.
- 매우 큰 엑셀은 전체를 메모리에 올리는 방식이라 부담이 될 가능성이 있음.
- 다시 인덱싱하면 모든 파일을 처음부터 처리함. (증분 인덱싱 예정)
- 현재 문서가 적어 검색이 쉬운 환경이며, 비슷한 문서가 늘면 정확도가 달라질 수 있음.
- 임베딩이 CPU로만 동작해 대량 문서 인덱싱은 오래 걸림.

## 배운 점
(직접 작성: 막혔던 부분, 의사결정 이유, 느낀 점, )