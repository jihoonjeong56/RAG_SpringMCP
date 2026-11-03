package com.example.ragmcp.tool;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Component;

@Component
public class PingTool {


    @Tool(description = "서버 연결 확인용. 'pong'과 서버 시간을 반환")
    public String ping() {
        return "pong" + java.time.LocalTime.now();
    }
}
