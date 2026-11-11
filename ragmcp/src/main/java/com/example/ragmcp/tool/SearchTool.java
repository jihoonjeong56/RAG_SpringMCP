package com.example.ragmcp.tool;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class SearchTool {

    // 토큰 절감을 위한 서버 쪽 상한 (모델이 크게 요청해도 이 값을 넘지 않음)
    private static final int MAX_TOP_K = 5;
    private static final int DEFAULT_TOP_K = 3;
    private static final int MAX_CHARS_PER_CHUNK = 900;
    private static final int MAX_TOTAL_CHARS = 3000;

    private final VectorStore vectorStore;

    @Tool(description = """
            인덱싱된 PDF 메뉴얼과 엑셀 문서에서 질분과 관련딘 내용을 검색한다.
            파일 전체를 읽지 말고 이 도구를 먼저 사용한다.
            결과에는 파일명과 위치(PDF는 페이지, 엑셀은 시트와 행 범위)가 포함된다.
            내용이 잘려 있거나 앞뒤 맥락이 더 필요하면 read_range 도구로 해당 위치를 추가로 읽는다.
            """)
    public String search(
            @ToolParam(description = "검색할 질문 또는 키워드. 문서에 나올 법한 표현으로 구체적으로 쓴다.") String query,
            @ToolParam(description = "가져올 결과 수. 기본 3, 최대 5", required = false) Integer topK,
            @ToolParam(description = "특정 파일로 한정할 때 파일 이름(확장자 포함). 모르면 생략", required = false) String source
    ){
        int k = (topK == null || topK < 1) ? DEFAULT_TOP_K : Math.min(topK, MAX_TOP_K);

        SearchRequest.Builder request = SearchRequest.builder().query(query).topK(k);
        if(source != null && !source.isBlank()){
            // 작은 따옴표는 필터 문법을 깨뜨리므로 제거
            request.filterExpression("source == '" + source.replace("'", "") + "'" );
        }

        List<Document> results = vectorStore.similaritySearch(request.build());
        if (results == null || results.isEmpty()) {
            return "검색 결과가 없습니다. 다른 표현으로 다시 검색해 보세요.";
        }

        StringBuilder out = new StringBuilder();
        int index = 1;
        for (Document d: results){
            String text = d.getText() == null ? "" : d.getText();
            boolean cut = text.length() > MAX_CHARS_PER_CHUNK;
            if (cut) {
                text = text.substring(0, MAX_CHARS_PER_CHUNK);
            }

            String block = "[" + index + "]" + location(d.getMetadata())
                    + (d.getScore() != null ? "(유사도 " + String.format("%.2f", d.getScore()) + ")" : "")
                    + "\n" + text + (cut ? " …(잘림)" : "") + "\n\n";
            // 전체 길이 상한을 넘으면 중단
            if (out.length() + block.length() > MAX_TOTAL_CHARS) {
                out.append("(길이 제한으로 나머지 결과는 생략했습니다. 범위를 좁혀 다시 검색하세요.)");
                break;
            }
            out.append(block);
            index++;
        }
        return out.toString().strip();
    }

    // 메타데이터로 "파일명 / 위치" 문자열을 만듦
    static String location(Map<String, Object> meta) {
        String source = String.valueOf(meta.getOrDefault("source", "?"));
        if ("pdf".equals(meta.get("type"))) {
            return source + " / " + meta.get("page") + "쪽";
        }
        return source + " / 시트 " + meta.get("sheet") + " / " + meta.get("rowStart") + "~" + meta.get("rowEnd") + "행";
    }
}
