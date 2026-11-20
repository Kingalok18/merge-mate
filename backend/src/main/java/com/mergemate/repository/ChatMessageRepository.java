package com.mergemate.repository;

import com.mergemate.entity.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    List<ChatMessage> findTop50ByUserIdAndRepoIdOrderByCreatedAtDesc(Long userId, Long repoId);

    @Modifying
    @Query("delete from ChatMessage m where m.repoId = :repoId")
    void deleteByRepoId(Long repoId);
}
