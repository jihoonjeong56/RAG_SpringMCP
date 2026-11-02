package com.example.ragmcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class RagmcpApplication {

	public static void main(String[] args) {
		SpringApplication.run(RagmcpApplication.class, args);
	}

    @Bean
    public ToolCallbackProvider tools(PingTool pingTool) {
        return MethodToolCallbackProvider.builder().toolObjects(pingTool).build();
    }

}
