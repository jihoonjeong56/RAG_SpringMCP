package com.example.ragmcp.controller;

import com.example.ragmcp.service.IngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/admin/ingest")
@RequiredArgsConstructor
public class IngestController {
    private final IngestService ingestService;

    // http://localhost:8080/admin/ingest/start
    @GetMapping("/start")
    public Map<String, Object> start(){
        boolean started = ingestService.start();
        Map<String, Object> status = new LinkedHashMap<>(ingestService.status());
        status.put("message", started ? "인덱싱을 시작했습니다.": "이미 실행중 입니다.");
        return status;
    }

    // http://localhost:8080/admin/ingest/status
    @GetMapping("/status")
    public Map<String, Object> status(){
        return ingestService.status();
    }
}
