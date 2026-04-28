package com.docqa.repository;

import com.docqa.model.ChatMessage;
import com.docqa.model.Document;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, UUID> {
    List<ChatMessage> findByDocumentOrderByCreatedAtAsc(Document document);
}
