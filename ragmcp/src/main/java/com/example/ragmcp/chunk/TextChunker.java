package com.example.ragmcp.chunk;

import java.util.ArrayList;
import java.util.List;

// 긴 글을 최대 글자수 (maxChars) 이하의 조각으로 나누는 도구
public class TextChunker {
    private  TextChunker() {
    }

    public static List<String> split(String text, int maxChars){
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }

        StringBuilder current = new  StringBuilder();

        // 줄바꿈 단위(문단/줄)로 자연스럽게 끊기 위해 줄 단위로 처리
        for (String line : text.split("\\n")){
            line = line.strip();
            if (line.isEmpty()) {
                continue;
            }

            // 한 줄이 너무 길면 강제로 잘라서 따로 저장
            while (line.length()> maxChars){
                flush(chunks, current);
                chunks.add(line.substring(0, maxChars));
                line = line.substring(maxChars);
            }

            // 현재 조각에 이 줄이 붙이면 넘치는 경우, 모아놓은걸 먼저 확정
            if (current.length() + line.length() + 1> maxChars){
                flush(chunks, current);
            }

            if (current.length()>0){
                current.append('\n');
            }
            current.append(line);
        }
        flush(chunks, current);
        return chunks;

    }

    //모아둔 내용을 조각으로 확정하고 비우는 메서드
    private static void flush(List<String> chunks, StringBuilder current) {
        if(current.length()>0){
            chunks.add(current.toString());
            current.setLength(0);
        }
    }
}
