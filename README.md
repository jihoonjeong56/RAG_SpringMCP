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
