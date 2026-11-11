package com.example.ragmcp;

import com.example.ragmcp.config.IngestProperties;
import com.example.ragmcp.tool.PingTool;
import com.example.ragmcp.tool.ReadRangeTool;
import com.example.ragmcp.tool.SearchTool;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@EnableConfigurationProperties(IngestProperties.class) // yaml 설정을 IngestProperties로 받도록 등록
public class RagmcpApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagmcpApplication.class, args);
    }

    // MCP 서버에 "이 도구를 외부에 공개"한다고 하는 등록
    @Bean
    public ToolCallbackProvider tools(PingTool pingTool, SearchTool searchTool, ReadRangeTool readRangeTool) {
        return MethodToolCallbackProvider.builder()
                .toolObjects(pingTool, searchTool, readRangeTool) // 도구 객체
                .build();
    }

}
