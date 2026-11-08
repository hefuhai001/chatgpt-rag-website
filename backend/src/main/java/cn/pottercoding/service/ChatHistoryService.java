package cn.pottercoding.service;

import cn.pottercoding.entity.ChatMessageEntity;
import cn.pottercoding.entity.ChatSessionEntity;
import cn.pottercoding.model.ChatMessage;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.repository.ChatMessageRepository;
import cn.pottercoding.repository.ChatSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 会话与对话记录的读写（Spring Data JPA）
 */
@Service
@RequiredArgsConstructor
public class ChatHistoryService {

    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";

    private static final String DEFAULT_TITLE = "新会话";
    private static final int TITLE_MAX_LENGTH = 30;

    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final UserService userService;

    /**
     * 新建会话（用户必须存在）
     */
    @Transactional
    public ChatSession createSession(String userId, String title) {
        userService.requireUser(userId);
        ChatSession session = new ChatSession(
                UUID.randomUUID().toString(),
                userId,
                title == null || title.isBlank() ? DEFAULT_TITLE : abbreviate(title.trim(), 128),
                0,
                null,
                null);
        // saveAndFlush：让 @CreationTimestamp / @UpdateTimestamp 在返回前回填
        return sessionRepository.saveAndFlush(ChatSessionEntity.from(session)).toModel();
    }

    @Transactional(readOnly = true)
    public List<ChatSession> listSessions(String userId) {
        return sessionRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(ChatSessionEntity::toModel)
                .toList();
    }

    @Transactional(readOnly = true)
    public ChatSession requireSession(String sessionId) {
        return findSession(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在：" + sessionId));
    }

    @Transactional(readOnly = true)
    public Optional<ChatSession> findSession(String sessionId) {
        return sessionRepository.findById(sessionId).map(ChatSessionEntity::toModel);
    }

    @Transactional
    public void deleteSession(String sessionId, String userId) {
        requireOwnedSession(sessionId, userId);
        // chat_message 由外键 ON DELETE CASCADE 一并清理
        sessionRepository.deleteById(sessionId);
    }

    @Transactional(readOnly = true)
    public List<ChatMessage> listMessages(String sessionId, String userId) {
        requireOwnedSession(sessionId, userId);
        return messageRepository.findBySessionIdOrderByCreatedAtAscIdAsc(sessionId).stream()
                .map(ChatMessageEntity::toModel)
                .toList();
    }

    /**
     * 会话必须存在且属于该用户，否则抛 IllegalArgumentException
     */
    private ChatSession requireOwnedSession(String sessionId, String userId) {
        ChatSession session = requireSession(sessionId);
        if (userId == null || !userId.equals(session.userId())) {
            throw new IllegalArgumentException("无权访问该会话");
        }
        return session;
    }

    /**
     * 追加一条消息，并同步会话的消息数与标题（首条提问作为标题）。
     * 会话实体处于托管态，修改后依赖脏检查落库。
     */
    @Transactional
    public ChatMessage appendMessage(String sessionId, String userId, String role, String content, String refs) {
        ChatSessionEntity session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在：" + sessionId));
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }

        ChatMessage message = new ChatMessage(
                UUID.randomUUID().toString(), sessionId, userId, role, content, refs, null);
        ChatMessage saved = messageRepository.save(ChatMessageEntity.from(message)).toModel();

        session.setMessageCount(session.getMessageCount() + 1);
        if (session.getMessageCount() == 1 && ROLE_USER.equals(role)) {
            session.setTitle(abbreviate(content.trim(), TITLE_MAX_LENGTH));
        }
        return saved;
    }

    @Transactional(readOnly = true)
    public int countMessages(String sessionId) {
        return messageRepository.countBySessionId(sessionId);
    }

    private static String abbreviate(String text, int maxLength) {
        String singleLine = text.replaceAll("\\s+", " ");
        return singleLine.length() <= maxLength ? singleLine : singleLine.substring(0, maxLength);
    }
}
