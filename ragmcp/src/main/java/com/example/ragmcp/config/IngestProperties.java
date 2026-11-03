package com.example.ragmcp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

// application.yaml의 rag.ingest 아래 값들을 자바 객체로 받아오는 클래스
// prefix가 "rag.ingest"라서 yaml의 rag → ingest 하위 항목과 연결됨
@ConfigurationProperties(prefix = "rag.ingest")
public record IngestProperties(
        List<String> folders,       // folders: 인덱싱할 폴더 목록
        List<String> extensions,    // extensions: 읽을 파일 형식 (pdf, xlsx)
        int pdfMinCharsPerPage,     // pdf-min-chars-per-page: 스캔본 의심 기준 글자 수
        int excelRowsPerChunk,      // excel-rows-per-chunk: 엑셀 청크당 행 수
        int maxChunkChars           // max-chunk-chars: 청크 최대 글자 수
) {
    // yaml의 하이픈 표기(pdf-min-chars-per-page)는
    // 자바의 카멜케이스(pdfMinCharsPerPage)로 자동 매핑됨
}