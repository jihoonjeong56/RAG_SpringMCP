package com.example.ragmcp.reader;

import com.example.ragmcp.chunk.TextChunker;
import com.example.ragmcp.config.IngestProperties;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;


import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class PdfReaderService {
    private final IngestProperties props;

    // 시험지 머리글: "2026년도 ... 필기시험 <과목명> 책형 N쪽"
    private static final Pattern EXAM_HEADER =
            Pattern.compile("^\\d{4}년도\\s.*?필기시험\\s+(.+?)\\s+책형\\s+\\d+쪽[ \\t]*$", Pattern.MULTILINE);

    private static final Pattern QUESTION_START = Pattern.compile("(?m)^(\\d{1,2})\\.\\s");

    // 읽기 결과: 만들어진 문서 조각들 + 통계 (스캔본 의심 페이지 수 확인용)
    public record PdfResult(List<Document> documents, int totalPages, int skippedPages) {

    }
    // 머리글을 "[과목명]"으로 줄임 (머리글이 없는 파일은 그대로 둠)
    private static String simplifyHeader(String text) {
        Matcher m = EXAM_HEADER.matcher(text);
        if (m.find()) {
            return text.substring(0, m.start()) + "[" + m.group(1) + "]" + text.substring(m.end());
        }
        return text;
    }

    public PdfResult read (Path pdfPath) throws IOException {
        List<Document> documents = new ArrayList<>();
        int skipped = 0;
        int totalPages;

        // try-with-resources: 읽고 나면 파일이 자동으로 닫힘 -> 메모리 누수 방지
        try(PDDocument pdf = Loader.loadPDF(pdfPath.toFile())){
            totalPages = pdf.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();

            for (int page = 1; page <= totalPages; page++) {
                // 페이지를 하나씩 읽어서 메모리 사용을 줄임
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdf).strip();
                text = simplifyHeader(text);

                // 글자가 거의 없으면 스팬본으로 보고 건더뛰
                if (text.length()< props.pdfMinCharsPerPage()){
                    skipped++;
                    continue;
                }

                //페이지 글을 최대 글자 수 기준으로 조각내기
                List<String> chunks = splitByQuestion(text);
                if(chunks.isEmpty()){
                    chunks = TextChunker.split(text, props.maxChunkChars()); // 문항 형식이 아니면 기존 방식
                }
                for(int i = 0; i < chunks.size(); i++){
                    Map<String, Object> metadata = new HashMap<>();
                    metadata.put("source", pdfPath.getFileName().toString());
                    metadata.put("path", pdfPath.toString());
                    metadata.put("type", "pdf");
                    metadata.put("page", page);
                    metadata.put("chunk",i);
                    documents.add(new Document(chunks.get(i), metadata));
                }
            }
        }
        return new PdfResult(documents, totalPages, skipped);
    }

    private List<String> splitByQuestion(String text){
        List<Integer> starts = new ArrayList<>();
        int expected = -1;
        Matcher m = QUESTION_START.matcher(text);
        while (m.find()){
            int no =  Integer.parseInt(m.group(1));
            if (expected == -1 || no == expected){
                starts.add(m.start());
                expected = no + 1;
            }
        }
        if (starts.size() <3){
            return new ArrayList<>();
        }

        String header = "";
        int firstNewline = text.indexOf('\n');
        if (text.startsWith("[") && firstNewline> 0){
            header = text.substring(0, firstNewline).strip()+"\n";
        }
        List<String> result = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++ ) {
            int end = (i + 1   < starts.size()) ? starts.get(i+1) : text.length();
            String block = text.substring(starts.get(i), end).strip();
            for(String piece : TextChunker.split(block, props.maxChunkChars())) {
                result.add(header + piece);
            }
        }
        return result;
    }
}
