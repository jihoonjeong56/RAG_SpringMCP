package com.example.ragmcp.reader;

import com.example.ragmcp.chunk.TextChunker;
import com.example.ragmcp.config.IngestProperties;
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

@Service
public class PdfReaderService {
    private final IngestProperties props;

    public PdfReaderService(IngestProperties props) {
        this.props = props;
    }

    // 읽기 결과: 만들어진 문서 조각들 + 통계 (스캔본 의심 페이지 수 확인용)
    public record PdfResult(List<Document> documents, int totalPages, int skippedPages) {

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

                // 글자가 거의 없으면 스팬본으로 보고 건더뛰
                if (text.length()< props.pdfMinCharsPerPage()){
                    skipped++;
                    continue;
                }

                //페이지 글을 최대 글자 수 기준으로 조각내기
                List<String> chunks = TextChunker.split(text, props.maxChunkChars());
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
}
