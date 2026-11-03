# RAG_SpringMCP

### spring boot와 spring ai 호환 테스트

```
gradlew.bat build -x test
```
## 1. 프로젝트 개요
| 항목 | 내용 |
|---|---|
| 기간 | 2026.10 ~ 진행 중 |
| 형태 | 개인 프로젝트 |
| 상태 | MCP 연결 검증 완료, 인덱싱 단계 진행 중 |

## 2. 문제 정의
- Claude Desktop 등 사용량 한도가 있는 AI는 FileSystem MCP로 폴더와 파일을 통째로 읽으면 토큰이 빠르게 소진됨
- 대용량 공공데이터(엑셀, PDF)는 특히 부담이 큼

## 3. 해결 방향
- 질문과 관련된 조각(chunk)만 검색해 반환하는 **RAG 방식 MCP 서버** 구현
- 임베딩과 검색을 **로컬(Ollama)** 에서 처리해 LLM 토큰 소비 없음
- Claude Desktop뿐 아니라 다른 AI·에이전트도 붙을 수 있도록 **HTTP(Streamable) 방식** 채택

## 4. 기술 스택
| 구분 | 기술 |
|---|---|
| 언어/프레임워크 | Java 21, Spring Boot 4, Gradle |
| AI/MCP | Spring AI 2.0 (MCP Server, webmvc) |
| 임베딩 | Ollama + bge-m3 (한국어·코드 혼합에 적합) |
| 벡터 저장소 | PostgreSQL + pgvector (Docker) |
| 문서 파싱 | Apache POI (엑셀), Apache PDFBox (PDF) |
| 클라이언트 | Claude Desktop (mcp-remote 중계) -> UI 편의성 |

## 5. 아키텍처
```
AI 클라이언트 (Claude Desktop 등)
        │  MCP (Streamable HTTP)
        ▼
Spring Boot MCP 서버 ── search / read_range 도구
        │
        ├─ Ollama (bge-m3) : 임베딩
        └─ PostgreSQL + pgvector : 벡터 검색
```

## 6. 진행 과정
1. **환경 준비**: JDK 21 확인, 포터블 Ollama 서버에 임베딩 모델 `bge-m3` 설치
2. **프로젝트 설정**: Spring AI BOM 도입, 스타터 의존성 최신 이름으로 정리, Java 툴체인 21 통일
3. **MCP 연결 검증**: `ping` 도구를 구현하고 Claude Desktop에서 호출해 서버 시간 응답 확인
4. **벡터 DB 준비**: Docker Desktop 설치 후 pgvector 컨테이너 구성 (진행 중)

## 7. 트러블슈팅
| 문제 | 원인 | 해결 |
|---|---|---|
| 빌드 실패 | Spring AI 의존성에 버전 관리 없음, 구버전 스타터 이름 사용 | BOM 추가, 스타터 이름 교체 |
| 앱 시작 실패 (DataSource 오류) | JPA·pgvector가 DB 접속 정보를 요구하는데 DB 미구성 | 연결 테스트 단계에서는 DB 의존성을 분리, 이후 DB 구성 후 복구 |
| IntelliJ 실행 시 LinkageError | IDE 실행 JDK와 컴파일 JDK 불일치 의심 | Project SDK, Gradle JVM을 21로 통일 |
| Claude Desktop의 HTTP MCP 직접 연결 어려움 | 로컬 HTTP 서버 연결 제약 | `mcp-remote`로 중계 |

## 8. 설계 포인트
- MCP 도구는 `search`, `read_range` 등 **최소한으로 구성**해 도구 정의 토큰도 절감
- top-k, 조각 길이, 총 글자 수 **상한을 서버에서 강제**
- 경로, 줄 번호 등 메타데이터 반환으로 필요한 범위만 추가 조회
- 변경분만 재임베딩하는 **증분 인덱싱** 예정

## 9. 앞으로의 계획
- [ ] pgvector 컨테이너 연동
- [ ] 엑셀·PDF 파싱과 청킹
- [ ] 임베딩 후 저장 (인덱싱 파이프라인)
- [ ] `search` / `read_range` 도구 구현과 검색 품질 튜닝
- [ ] 다른 AI 클라이언트 연결
- [ ] 토큰 절감 효과 측정 (FileSystem MCP 대비)

## 10. 배운 점
(직접 작성: 막혔던 부분, 의사결정 이유, 느낀 점, )
