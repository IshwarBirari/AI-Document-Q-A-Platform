package com.docqa.controller;

import com.docqa.model.ChatMessage;
import com.docqa.model.Document;
import com.docqa.model.User;
import com.docqa.repository.ChatMessageRepository;
import com.docqa.repository.DocumentRepository;
import com.docqa.repository.UserRepository;
import com.docqa.service.DocumentService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
@RequestMapping("/api")
public class DocumentController {

    private final DocumentRepository documentRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final DocumentService documentService;

    public DocumentController(DocumentRepository documentRepository,
                              ChatMessageRepository chatMessageRepository,
                              UserRepository userRepository,
                              DocumentService documentService) {
        this.documentRepository = documentRepository;
        this.chatMessageRepository = chatMessageRepository;
        this.userRepository = userRepository;
        this.documentService = documentService;
    }

    private User getCurrentUser(UserDetails userDetails) {
        return userRepository.findByEmail(userDetails.getUsername())
                .orElseThrow(() -> new RuntimeException("User not found"));
    }

    // Upload PDF
    @PostMapping("/documents/upload")
    public ResponseEntity<?> uploadDocument(@RequestParam("file") MultipartFile file,
                                             @AuthenticationPrincipal UserDetails userDetails) {
        if (file.isEmpty() || !Objects.requireNonNull(file.getOriginalFilename()).endsWith(".pdf")) {
            return ResponseEntity.badRequest().body(Map.of("error", "Only PDF files are allowed"));
        }
        try {
            User user = getCurrentUser(userDetails);
            Document doc = documentService.uploadAndIndex(file, user);
            return ResponseEntity.ok(docToMap(doc));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage()));
        }
    }

    // List documents
    @GetMapping("/documents")
    public ResponseEntity<?> listDocuments(@AuthenticationPrincipal UserDetails userDetails) {
        User user = getCurrentUser(userDetails);
        List<Map<String, Object>> docs = documentRepository.findByUserOrderByUploadedAtDesc(user)
                .stream().map(this::docToMap).toList();
        return ResponseEntity.ok(docs);
    }

    // Get single document
    @GetMapping("/documents/{id}")
    public ResponseEntity<?> getDocument(@PathVariable UUID id,
                                          @AuthenticationPrincipal UserDetails userDetails) {
        User user = getCurrentUser(userDetails);
        return documentRepository.findByIdAndUser(id, user)
                .map(doc -> ResponseEntity.ok(docToMap(doc)))
                .orElse(ResponseEntity.notFound().build());
    }

    // Delete document
    @DeleteMapping("/documents/{id}")
    public ResponseEntity<?> deleteDocument(@PathVariable UUID id,
                                             @AuthenticationPrincipal UserDetails userDetails) {
        User user = getCurrentUser(userDetails);
        return documentRepository.findByIdAndUser(id, user)
                .map(doc -> {
                    chatMessageRepository.findByDocumentOrderByCreatedAtAsc(doc).forEach(chatMessageRepository::delete);
                    documentRepository.delete(doc);
                    return ResponseEntity.ok(Map.of("message", "Document deleted"));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // Ask a question
    @PostMapping("/chat/{docId}")
    public ResponseEntity<?> chat(@PathVariable UUID docId,
                                   @RequestBody Map<String, String> body,
                                   @AuthenticationPrincipal UserDetails userDetails) {
        String question = body.get("question");
        if (question == null || question.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Question is required"));
        }

        User user = getCurrentUser(userDetails);
        Document doc = documentRepository.findByIdAndUser(docId, user)
                .orElse(null);

        if (doc == null) return ResponseEntity.notFound().build();
        if (!"READY".equals(doc.getStatus())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Document is not ready. Status: " + doc.getStatus()));
        }

        try {
            Map<String, Object> result = documentService.queryDocument(doc, question);
            String answer = (String) result.getOrDefault("answer", "No answer generated.");

            ChatMessage msg = new ChatMessage();
            msg.setDocument(doc);
            msg.setQuestion(question);
            msg.setAnswer(answer);
            chatMessageRepository.save(msg);

            return ResponseEntity.ok(Map.of(
                    "question", question,
                    "answer", answer,
                    "docId", docId
            ));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(Map.of("error", e.getMessage()));
        }
    }

    // Get chat history
    @GetMapping("/chat/{docId}/history")
    public ResponseEntity<?> getChatHistory(@PathVariable UUID docId,
                                             @AuthenticationPrincipal UserDetails userDetails) {
        User user = getCurrentUser(userDetails);
        Document doc = documentRepository.findByIdAndUser(docId, user)
                .orElse(null);
        if (doc == null) return ResponseEntity.notFound().build();

        List<Map<String, Object>> history = chatMessageRepository
                .findByDocumentOrderByCreatedAtAsc(doc)
                .stream()
                .map(msg -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", msg.getId());
                    m.put("question", msg.getQuestion());
                    m.put("answer", msg.getAnswer());
                    m.put("createdAt", msg.getCreatedAt());
                    return m;
                }).toList();

        return ResponseEntity.ok(history);
    }

    private Map<String, Object> docToMap(Document doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", doc.getId());
        m.put("fileName", doc.getFileName());
        m.put("status", doc.getStatus());
        m.put("pageCount", doc.getPageCount());
        m.put("chunkCount", doc.getChunkCount());
        m.put("uploadedAt", doc.getUploadedAt());
        return m;
    }
}
