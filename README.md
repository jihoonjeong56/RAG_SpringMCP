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
| 상태 | MCP 연결 검증 완료, 인덱싱 단계 진행 중 |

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
Spring Boot MCP 서버 ── search / read_range 도구
        │
        ├─ Ollama (bge-m3) : 임베딩
        └─ PostgreSQL + pgvector : 벡터 검색
```
## 구조

```
com.example.ragmcp
├─ RagmcpApplication
├─ config   : 설정 (IngestProperties)
├─ tool     : AI에게 공개하는 MCP 도구 (PingTool)
├─ reader   : 파일 읽기 (PdfReaderService, ExcelReaderService)
└─ chunk    : 텍스트 분할 (TextChunker)
```

## 문서 처리 방식

| 형식 | 읽기 | 청킹 | 저장하는 메타데이터 |
|---|---|---|---|
| PDF | 페이지 단위로 텍스트 추출 | 페이지 글을 최대 글자 수 기준으로 분할 | 파일명, 경로, 페이지 번호, 조각 번호 |
| Excel (.xlsx) | 시트별 첫 내용 줄을 헤더로 사용 | 설정한 행 수(기본 20행)씩 묶고, 각 행을 `헤더: 값 \| 헤더: 값`으로 변환 | 파일명, 경로, 시트명, 시작·끝 행, 조각 번호 |

- 글자가 거의 없는 PDF 페이지는 스캔본으로 보고 건너뛰며, 로그로 표시합니다.
- 엑셀 수식 셀은 저장된 계산 결과값을 사용합니다.
- 엑셀 청크 앞에는 `[파일명 / 시트명 / 시작~끝행]`을 붙여 출처를 알 수 있게 합니다.

## 진행 과정
1. **환경 준비**: JDK 21 확인, 포터블 Ollama 서버에 임베딩 모델 `bge-m3` 설치
2. **프로젝트 설정**: Spring AI BOM 도입, 스타터 의존성 최신 이름으로 정리, Java 툴체인 21 통일
3. **MCP 연결 검증**: `ping` 도구를 구현하고 Claude Desktop에서 호출해 서버 시간 응답 확인
4. **벡터 DB 준비**: Docker Desktop 설치 후 pgvector 컨테이너 구성 (진행 중)

## 실행 순서

1. Docker Desktop 실행 후 `ragdb` 컨테이너 시작
2. Ollama 서버 시작 (`start_ollama.bat`)
3. Spring Boot 실행 (`RagmcpApplication`)
4. Claude Desktop 실행 (Spring Boot 재시작 시 Claude Desktop도 다시 시작해야 연결됨)
        -> 실행 후 새 세션(채팅) 열어서 Ping 도구 호출 해보기 : MCP 연결 확인용

## 설정

- DB 비밀번호는 `ragmcp/.env`의 `DB_PASSWORD`로 관리하며, `.gitignore`에 포함.
- 인덱싱할 폴더, 청크 크기 등은 `application.yaml`의 `rag.ingest`에서 변경.

```
DB_PASSWORD=your_password
```

## 트러블슈팅
| 문제 | 원인 | 해결 |
|---|---|---|
| 빌드 실패 | Spring AI 의존성에 버전 관리 없음, 구버전 스타터 이름 사용 | BOM 추가, 스타터 이름 교체 |
| 앱 시작 실패 (DataSource 오류) | JPA·pgvector가 DB 접속 정보를 요구하는데 DB 미구성 | 연결 테스트 단계에서는 DB 의존성을 분리, 이후 DB 구성 후 복구 |
| IntelliJ 실행 시 LinkageError | IDE 실행 JDK와 컴파일 JDK 불일치 의심 | Project SDK, Gradle JVM을 21로 통일 |
| Claude Desktop의 HTTP MCP 직접 연결 어려움 | 로컬 HTTP 서버 연결 제약 | `mcp-remote`로 중계 |

## 설계 포인트
- MCP 도구는 `search`, `read_range` 등 **최소한으로 구성**해 도구 정의 토큰도 절감
- top-k, 조각 길이, 총 글자 수 **상한을 서버에서 강제**
- 경로, 줄 번호 등 메타데이터 반환으로 필요한 범위만 추가 조회
- 변경분만 재임베딩하는 **증분 인덱싱** 예정

## 진행 현황

- [x] 환경 구축 (JDK, Ollama, `bge-m3`, Docker, pgvector)
- [x] Spring AI MCP 서버 구성과 `ping` 도구로 Claude Desktop 연결 확인
- [x] DB 연결과 인덱싱 설정 (`application.yaml`, `IngestProperties`)
- [x] PDF 읽기와 청킹 코드 작성 (`PdfReaderService`, `TextChunker`)
- [x] 엑셀 읽기와 청킹 코드 작성 (`ExcelReaderService`)
- [ ] 인덱싱 실행 흐름 (폴더 탐색, 임베딩, `vector_store` 저장)
- [ ] MCP 도구 `search`, `read_range` 구현
- [ ] 다른 AI 클라이언트 연결 확인

## 설계 메모

- 검색 결과는 상위 k개, 조각당 글자 수 상한을 서버에서 강제해 토큰 사용량을 제한.
- 청크마다 출처(파일명, 페이지 또는 시트·행 범위)를 메타데이터로 저장해, 필요한 부분만 추가로 읽을 수 있게 구성.
- 엑셀은 열 이름이 함께 들어간 문장으로 바꿔 저장해 검색 정확도를 향.

## 알려진 한계

- `.xlsx`만 지원하고 `.xls`는 지원하지 않음.
- 엑셀 병합 셀은 첫 칸에만 값이 있어, 나머지 칸은 빈 값으로 Read.
- 스캔본 PDF는 OCR 없이 생략.
- 매우 큰 엑셀은 전체를 메모리에 올리는 방식이라 부담이 될 가능성이 있음.

## 배운 점
(직접 작성: 막혔던 부분, 의사결정 이유, 느낀 점, )
