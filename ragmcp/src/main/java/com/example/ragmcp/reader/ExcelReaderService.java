package com.example.ragmcp.reader;

import com.example.ragmcp.chunk.TextChunker;
import com.example.ragmcp.config.IngestProperties;
import org.apache.poi.ss.usermodel.*;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ExcelReaderService {
    private final IngestProperties props;
    private final DataFormatter formatter = new DataFormatter();

    public ExcelReaderService(IngestProperties props) {
        this.props = props;
    }

    // 읽기 결과: 문서 조각들 + 통계 (시트 수, 읽은 데이터 행 수)
    public record ExcelResult(List<Document> documents, int sheetCount, int rowCount) {
    }

    public ExcelResult read(Path excelPath) throws IOException {
        List<Document> documents = new ArrayList<>();
        int rowCount = 0;
        int sheetCount;

        // 읽기 전용으로 열고, 다 읽으면 자동으로 닫음
        try (Workbook workbook = WorkbookFactory.create(excelPath.toFile(), null, true)) {
            sheetCount = workbook.getNumberOfSheets();
            for (int i = 0; i < sheetCount; i++) {
                rowCount += readSheet(excelPath, workbook.getSheetAt(i), documents);
            }
        }
        return new ExcelResult(documents, sheetCount, rowCount);
    }

    // 시트 하나를 읽어 documents에 추가하고, 읽은 데이터 행 수를 반환
    private int readSheet(Path path, Sheet sheet, List<Document> documents) {
        List<String> headers = null; //시트의 첫 내용이 있늕 줄을 헤더로 사용
        List<String> batch = new ArrayList<>();
        int batchStartRow = -1;
        int batchEndRow = -1;
        int dataRows = 0;

        for (Row row : sheet) {
            int rowNumber = row.getRowNum() + 1; // 엑셀에 보이는 행 번호 1부터

            // 첫 내용 있는 줄 = 헤더
            if (headers == null) {
                List<String> found = readHeader(row);
                if (found != null) {
                    headers = found;
                }
                continue;
            }

            String rowText = toRowText(row, headers);
            if (rowText.isEmpty()) { // 빈 행은 건너뜀
                continue;
            }

            if (batch.isEmpty()) {
                batchStartRow = rowNumber;
            }
            batch.add(rowText);
            batchEndRow = rowNumber;
            dataRows++;

            // 설정한 행 수가 모이면 청크로 확정
            if (batch.size() >= props.excelRowsPerChunk()) {
                flush(path, sheet.getSheetName(), batch, batchStartRow, batchEndRow, documents);
                batch.clear();
            }
        }
        flush(path, sheet.getSheetName(), batch, batchStartRow, batchEndRow, documents);
        return dataRows;
    }


    // 행이 비어 있으면 null, 내용이 있으면 헤더 목록을 반환
    private List<String> readHeader(Row row) {
        List<String> names = new ArrayList<>();
        boolean hasContent = false;
        int last = Math.max(row.getLastCellNum(), 0);
        for (int c = 0; c < last; c++) {
            String text = cellText(row.getCell(c));
            if (!text.isEmpty()) {
                hasContent = true;
            }
            names.add(text);
        }
        return hasContent ? names : null;
    }

    // 한 행을 "헤더:값 | 헤더:값"  형태의 문장으로 변한 (값이 있는 칸만)
    private String toRowText(Row row, List<String> headers) {
        List<String> parts = new ArrayList<>();
        int last = Math.max(row.getLastCellNum(), 0);
        for (int c = 0; c < last; c++) {
            String value = cellText(row.getCell(c));
            if (value.isEmpty()) {
                continue;
            }
            String label = (c < headers.size() && !headers.get(c).isEmpty()) ? headers.get(c) : "열" + (c + 1);
            parts.add(label + ": " + value);
        }
        return String.join(" | ", parts);
    }

    // 모아둔 행들을 Document로 만들어 추가
    private void flush(Path path, String sheetName, List<String> batch, int startRow, int endRow, List<Document> documents) {
        if (batch.isEmpty()) {
            return;
        }
        String prefix = "[" + path.getFileName() + "/" + sheetName + "/" + startRow + "~" + endRow + "행]\n";
        String body = String.join("\n", batch);

        // 길이 상한을 넘으면 글자 수 기준으로 다시 나눔
        List<String> pieces = TextChunker.split(body, props.maxChunkChars());
        for (int i = 0; i < pieces.size(); i++) {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("source", path.getFileName().toString()); // 파일이름
            metadata.put("path", path.toString()); //전체 경로
            metadata.put("type", "xlsx"); // 파일 종류
            metadata.put("sheet", sheetName); // 시트 이름
            metadata.put("rowStart", startRow); //시작 행
            metadata.put("rowEnd", endRow); //끝 행
            metadata.put("chunk", i); // 행 묶음 안의 조각 번호
            documents.add(new Document(prefix + pieces.get(i), metadata));
        }
    }

    // 셀 하나를 문자열로 변환 (수식 셀은 저장된 계산 결과를 사용)
    private String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return switch (cell.getCachedFormulaResultType()) {
                case STRING -> cell.getStringCellValue().strip();
                case NUMERIC -> formatter.formatRawCellContents(
                        cell.getNumericCellValue(),
                        cell.getCellStyle().getDataFormat(),
                        cell.getCellStyle().getDataFormatString()).strip();
                case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
                default -> "";
            };
        }
        return  formatter.formatCellValue(cell).strip();
    }
}
