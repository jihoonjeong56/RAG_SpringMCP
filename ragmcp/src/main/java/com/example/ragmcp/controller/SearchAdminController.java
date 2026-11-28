package com.example.ragmcp.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class SearchAdminController {

    private final VectorStore vectorStore;

    @GetMapping("/search")
    public Map<String, Object> search(
            @RequestParam("q") String q,
            @RequestParam(value = "k", defaultValue = "10") int k,
            @RequestParam(value = "source", required = false) String source,
            @RequestParam(value = "full", defaultValue = "false") boolean full
    ) {
        int topK = Math.max(1, Math.min(k, 20));

        SearchRequest.Builder request = SearchRequest.builder().query(q).topK(topK);
        if (source != null && !source.isBlank()) {
            // 작은따옴표는 필터 문법을 깨뜨리므로 제거
            request.filterExpression("source == '" + source.replace("'", "") + "'");
        }

        long begin = System.nanoTime();
        List<Document> docs = vectorStore.similaritySearch(request.build());
        long elapsedMs = (System.nanoTime() - begin) / 1_000_000;// 검색에 걸린 시간 (질문 임베딩 포함)

        List<Map<String, Object>> results = new ArrayList<>();
        int rank = 1;
        if (docs != null) {
            for (Document d : docs) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("rank", rank++);
                item.put("source", d.getMetadata().get("source"));
                item.put("type", d.getMetadata().get("type"));
                item.put("pages", d.getMetadata().get("page"));
                item.put("sheet", d.getMetadata().get("sheet"));
                item.put("rowStart", d.getMetadata().get("rowStart"));
                item.put("rowEnd", d.getMetadata().get("rowEnd"));
                item.put("score", d.getScore());
                String text = d.getText() == null ? "" : d.getText();
                item.put("length", text.length());
                item.put("preview", text.length() > 300 ? text.substring(0,300): text);
                if(full){
                    item.put("text", text);  // 조각 전체 글 (평가 스크립트용)
                }
                results.add(item);
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", q);
        body.put("elapsedMs", elapsedMs);
        body.put("results", results);
        return body;
    }
}
