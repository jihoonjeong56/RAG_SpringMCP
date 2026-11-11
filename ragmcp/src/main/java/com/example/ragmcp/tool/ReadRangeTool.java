package com.example.ragmcp.tool;

import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class ReadRangeTool {

    private static final int MAX_PAGES = 5;          // 한 번에 읽을 수 있는 최대 페이지 수
    private static final int MAX_ROWS = 100;         // 한 번에 읽을 수 있는 최대 행 수
    private static final int MAX_TOTAL_CHARS = 6000; // 한 번에 돌려주는 최대 글자 수

    private final JdbcTemplate jdbc;

    @Tool(description = """
            search 결과의 앞뒤 맥락이 더 필요할 때, 특정 파일의 지정한 위치만 추가로 읽는다.
            PDF는 startPage와 endPage(최대 5쪽), 엑셀은 sheet와 startRow, endRow(최대 100행)를 지정한다.
            파일 전체를 읽는 용도가 아니므로 필요한 범위만 지정한다.
            """)
    public String readRange(
            @ToolParam(description = "파일 이름(확장자 포함). search 결과에 표시된 이름 그대로") String source,
            @ToolParam(description = "PDF 시작 페이지", required = false) Integer startPage,
            @ToolParam(description = "PDF 끝 페이지. 생략하면 시작 페이지만 읽음", required = false) Integer endPage,
            @ToolParam(description = "엑셀 시트 이름", required = false) String sheet,
            @ToolParam(description = "엑셀 시작 행", required = false) Integer startRow,
            @ToolParam(description = "엑셀 끝 행. 생략하면 시작 행부터 20행", required = false) Integer endRow
    ) {
        List<Map<String,Object>> rows;

        if (startPage != null ){
            int end = (endPage == null) ? startPage: endPage;
            end = Math.min(end, startPage + MAX_PAGES -1); //최대 페이지 수 제한
            rows = jdbc.queryForList("""
                    SELECT content, metadata::text AS metadata
                    FROM vector_store
                    WHERE metadata::jsonb ->> 'source' = ?
                      AND metadata::jsonb ->> 'type' = 'pdf'
                      AND (metadata::jsonb ->> 'page')::int BETWEEN ? AND ?
                    ORDER BY (metadata::jsonb ->> 'page')::int, (metadata::jsonb ->> 'chunk')::int
                    """, source, startPage, end);
        } else if (sheet != null && startRow != null){
            int end = (endRow == null) ? startRow + 19 : endRow;
            end = Math.min(end, startRow + MAX_ROWS - 1);         // 최대 행 수 제한
            // 요청한 행 범위와 겹치는 조각을 모두 가져옴
            rows = jdbc.queryForList("""
                    SELECT content, metadata::text AS metadata
                    FROM vector_store
                    WHERE metadata::jsonb ->> 'source' = ?
                      AND metadata::jsonb ->> 'type' = 'xlsx'
                      AND metadata::jsonb ->> 'sheet' = ?
                      AND (metadata::jsonb ->> 'rowEnd')::int >= ?
                      AND (metadata::jsonb ->> 'rowStart')::int <= ?
                    ORDER BY (metadata::jsonb ->> 'rowStart')::int, (metadata::jsonb ->> 'chunk')::int
                    """, source, sheet, startRow, end);
        } else {
            return "PDF는 startPage를, 엑셀은 sheet와 startRow를 지정해야 합니다.";
        }

        if (rows.isEmpty()) {
            return "해당 위치의 내용이 없습니다. 파일 이름과 위치를 search 결과와 똑같이 지정했는지 확인하세요.";
        }
        StringBuilder out = new StringBuilder();
        for (Map<String, Object> row : rows) {
            String content = String.valueOf(row.get("content"));
            if (out.length() + content.length() > MAX_TOTAL_CHARS) {
                out.append("\n(길이 제한으로 여기까지만 반환합니다. 범위를 나눠서 다시 요청하세요.)");
                break;
            }
            out.append(content).append("\n\n");
        }
        return out.toString().strip();
    }
}
