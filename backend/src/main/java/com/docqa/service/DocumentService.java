package com.docqa.service;

import com.docqa.model.Document;
import com.docqa.model.User;
import com.docqa.repository.DocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.*;
import java.util.Map;

@Service
public class DocumentService {

    private static final Logger logger = LoggerFactory.getLogger(DocumentService.class);

    private final DocumentRepository documentRepository;
    private final RestTemplate restTemplate;

    @Value("${rag.service.url}")
    private String ragServiceUrl;

    @Value("${local.upload.path:/app/uploads}")
    private String localUploadPath;

    public DocumentService(DocumentRepository documentRepository) {
        this.documentRepository = documentRepository;
        this.restTemplate = new RestTemplate();
    }

    public Document uploadAndIndex(MultipartFile file, User user) throws IOException {
        // Save file FIRST before any DB insert
        Path uploadDir = Paths.get(localUploadPath);
        Files.createDirectories(uploadDir);

        // Temporary name using timestamp
        String fileName = System.currentTimeMillis() + "_" + file.getOriginalFilename();
        Path filePath = uploadDir.resolve(fileName);
        Files.copy(file.getInputStream(), filePath, StandardCopyOption.REPLACE_EXISTING);

        // NOW save to DB with storage_path already set
        Document doc = new Document();
        doc.setUser(user);
        doc.setFileName(file.getOriginalFilename());
        doc.setStoragePath(filePath.toString());
        doc.setStatus("PROCESSING");
        doc = documentRepository.save(doc);

        // Rename file to use the actual doc ID
        Path renamedPath = uploadDir.resolve(doc.getId() + "_" + file.getOriginalFilename());
        Files.move(filePath, renamedPath, StandardCopyOption.REPLACE_EXISTING);
        doc.setStoragePath(renamedPath.toString());
        documentRepository.save(doc);

        // Send to RAG service for indexing
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            Map<String, String> body = Map.of(
                    "doc_id", doc.getId().toString(),
                    "pdf_path", renamedPath.toString()
            );
            HttpEntity<Map<String, String>> request = new HttpEntity<>(body, headers);
            ResponseEntity<Map> response = restTemplate.postForEntity(
                    ragServiceUrl + "/ingest", request, Map.class);

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Map<?, ?> responseBody = response.getBody();
                Object chunks = responseBody.get("chunks");
                Object pages = responseBody.get("pages");
                doc.setChunkCount(chunks != null ? ((Number) chunks).intValue() : 0);
                doc.setPageCount(pages != null ? ((Number) pages).intValue() : 0);
                doc.setStatus("READY");
            } else {
                doc.setStatus("ERROR");
            }
        } catch (Exception e) {
            logger.error("RAG indexing failed for doc {}: {}", doc.getId(), e.getMessage());
            doc.setStatus("ERROR");
        }

        return documentRepository.save(doc);
    }

    public Map<String, Object> queryDocument(Document doc, String question) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, String> body = Map.of(
                "doc_id", doc.getId().toString(),
                "question", question
        );
        HttpEntity<Map<String, String>> request = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(
                ragServiceUrl + "/query", request, Map.class);

        if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
            return (Map<String, Object>) response.getBody();
        }
        return Map.of("answer", "Sorry, I could not process your question.");
    }
}