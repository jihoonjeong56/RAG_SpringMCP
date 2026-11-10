package com.example.ragmcp.service;

import com.example.ragmcp.config.IngestProperties;
import com.example.ragmcp.reader.ExcelReaderService;
import com.example.ragmcp.reader.PdfReaderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

@Service
public class IngestService {
    private static final Logger log = LoggerFactory.getLogger(IngestService.class);
    private static final int BATCH_SIZE = 16; // 한 번에 임베딩해서 저장할 조각 수 (CPU 임베딩이 느려서 작게 설정)

    private final IngestProperties props;
    private final PdfReaderService pdfReader;
    private final ExcelReaderService excelReader;
    private final VectorStore vectorStore;  // pgvector 저장소(Spring AI가 자동으로 만들어 줌)

    // 인덱싱은 오래 걸리므로 별도 스레드 하나에서 실행
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false); // 중복 실행 방지

    // 진행 상황
    private volatile int totalFiles;
    private final AtomicInteger doneFiles = new AtomicInteger();
    private final AtomicInteger failedFiles = new AtomicInteger();
    private final AtomicInteger storedChunks = new AtomicInteger();
    private final AtomicInteger skippedPages = new AtomicInteger();
    private volatile String currentFile = "";
    private volatile Instant startAt;
    private volatile Instant finishedAt;

    public IngestService(IngestProperties props, PdfReaderService pdfReader, ExcelReaderService excelReader, VectorStore vectorStore) {
        this.props = props;
        this.pdfReader = pdfReader;
        this.excelReader = excelReader;
        this.vectorStore = vectorStore;
    }

    // 인덱싱 시작. 이미 실행중이면 false
    public boolean start() {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        executor.submit(this::runAll);
        return true;
    }

    // 진행 상황 조회
    public Map<String, Object> status() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("running", running.get());
        map.put("totalFiles", totalFiles);
        map.put("doneFiles", doneFiles.get());
        map.put("failedFiles", failedFiles.get());
        map.put("storedChunks", storedChunks.get());
        map.put("skippedPages", skippedPages.get());
        map.put("currentFile", currentFile);
        map.put("startAt", startAt);
        map.put("finishedAt", finishedAt);
        return map;
    }

    private void runAll() {
        try {
            // 진행 상황 초기화
            doneFiles.set(0);
            failedFiles.set(0);
            storedChunks.set(0);
            skippedPages.set(0);
            currentFile = "";
            startAt = Instant.now();
            finishedAt = null;

            List<Path> files = collectFiles();
            totalFiles = files.size();
            log.info("[인덱싱] 시작: 대상 파일 {}개", totalFiles);

            for (Path file : files) {
                currentFile = file.toString();
                processFile(file);
                doneFiles.incrementAndGet();
            }
            log.info("[인덱싱] 완료: 성공 {}개, 실패 {}개, 저장한 조각 {}개, 건너뛴 PDF 페이지 {}개",
                    doneFiles.get() - failedFiles.get(), failedFiles.get(),
                    storedChunks.get(), skippedPages.get());
        } catch (Exception e) {
            log.error("[인덱싱] 중단됨", e);

        } finally {
            currentFile = "";
            finishedAt = Instant.now();
            running.set(false);
        }
    }

    // 설정된 폴더들을 하위 폴더까지 훓어 대상 파일 목록을 만듬
    private List<Path> collectFiles() {
        List<Path> result = new ArrayList<>();
        for (String folder : props.folders()) {
            Path root = Path.of(folder);
            if (!Files.isDirectory(root)) {
                log.warn("[인덱싱] 폴더를 찾을 수 없어 건너뜀: {}", root);
                continue;
            }
            try (Stream<Path> stream = Files.walk(root)) {
                stream.filter(Files::isRegularFile)
                        .filter(this::isTarget)
                        .forEach(result::add);
            } catch (IOException e) {
                log.warn("[인덱싱] 폴더 탐색 실패: {} ({})", root, e.getMessage());
            }
        }
        return result;
    }

    // 설정한 확장자인지 확인(엑셀 임시 파일 ~$로 시작하는 파일은 제외)
    private boolean isTarget(Path path) {
        String name = path.getFileName().toString();
        if (name.startsWith("~$")) {
            return false;
        }
        String ext = extensionOf(name);
        return props.extensions().stream().anyMatch(e -> e.equalsIgnoreCase(ext));
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }


    private void processFile(Path file) {
        long begin = System.currentTimeMillis();
        try {
            String ext = extensionOf(file.getFileName().toString());
            List<Document> docs;

            if ("pdf".equals(ext)) {
                PdfReaderService.PdfResult result = pdfReader.read(file);
                docs = result.documents();
                skippedPages.addAndGet(result.skippedPages());
                if (result.skippedPages() > 0) {
                    log.warn("[인덱싱] 스캔본 의심 페이지 {}/{}쪽 건너뜀: {}",
                            result.skippedPages(), result.totalPages(), file.getFileName());
                }
            } else if ("xlsx".equals(ext)) {
                docs = excelReader.read(file).documents();
            } else {
                return;
            }

            if (docs.isEmpty()) {
                log.warn("[인덱싱] 추출된 내용이 없어 건너뜀: {}", file.getFileName());
                return;
            }

            // 같은 파일을 다시 인덱싱할 때 중복이 쌓이지 않도록, 기존 조각을 먼저 삭제
            String fileKey = sha256(file.toAbsolutePath().toString());
            vectorStore.delete("fileKey == '" + fileKey + "'");

            // 모든 조각에 fileKey를 메타데이터로 추가
            List<Document> keyed = new ArrayList<>();
            for (Document d : docs) {
                Map<String, Object> metadata = new HashMap<>(d.getMetadata());
                metadata.put("fileKey", fileKey);
                keyed.add(Document.builder().text(d.getText()).metadata(metadata).build());
            }

            // 16개씩 나눠서 임베딩 + 저장
            for (int i = 0; i < keyed.size(); i+= BATCH_SIZE){
                List<Document> batch = new ArrayList<>(keyed.subList(i, Math.min(i + BATCH_SIZE, keyed.size())));
                vectorStore.add(batch);
                storedChunks.addAndGet(batch.size());
            }
            log.info("[인덱싱] ({}/{}) {} → 조각 {}개, {}초",
                    doneFiles.get() + 1, totalFiles, file.getFileName(), keyed.size(),
                    (System.currentTimeMillis() - begin) / 1000);
        } catch (Exception e){
            failedFiles.incrementAndGet();
            log.error("[인덱싱] 실패: {} ({})", file, e.toString());
        }
    }

    // 경로를 고정 길이 문자열로 바꿈 (파일 식별용 키)
    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        }catch (NoSuchAlgorithmException e  ){
            throw new IllegalStateException(e);
        }
    }

}
