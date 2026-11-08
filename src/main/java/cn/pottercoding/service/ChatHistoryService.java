package cn.pottercoding.service;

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
 * 会话与对话记录的读写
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
    public ChatSession createSession(String userId, String title) {
        userService.requireUser(userId);
        ChatSession session = new ChatSession(
                UUID.randomUUID().toString(),
                userId,
                title == null || title.isBlank() ? DEFAULT_TITLE : abbreviate(title.trim(), 128),
                0,
                null,
                null);
        sessionRepository.insert(session);
        return sessionRepository.findById(session.id()).orElse(session);
    }

    public List<ChatSession> listSessions(String userId) {
        return sessionRepository.listByUser(userId);
    }

    public ChatSession requireSession(String sessionId) {
        return sessionRepository.findById(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在：" + sessionId));
    }

    public Optional<ChatSession> findSession(String sessionId) {
        return sessionRepository.findById(sessionId);
    }

    public void deleteSession(String sessionId) {
        if (!sessionRepository.delete(sessionId)) {
            throw new IllegalArgumentException("会话不存在：" + sessionId);
        }
    }

    public List<ChatMessage> listMessages(String sessionId) {
        requireSession(sessionId);
        return messageRepository.listBySession(sessionId);
    }

    /**
     * 追加一条消息，并同步会话的消息数与标题（首条提问作为标题）
     */
    @Transactional
    public ChatMessage appendMessage(String sessionId, String userId, String role, String content, String refs) {
        ChatSession session = requireSession(sessionId);
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }
        String newTitle = session.messageCount() == 0 && ROLE_USER.equals(role)
                ? abbreviate(content.trim(), TITLE_MAX_LENGTH)
                : null;

        ChatMessage message = new ChatMessage(
                UUID.randomUUID().toString(), sessionId, userId, role, content, refs, null);
        messageRepository.insert(message);
        sessionRepository.touchAfterMessage(sessionId, newTitle);
        return message;
    }

    public int countMessages(String sessionId) {
        return messageRepository.countBySession(sessionId);
    }

    private static String abbreviate(String text, int maxLength) {
        String singleLine = text.replaceAll("\\s+", " ");
        return singleLine.length() <= maxLength ? singleLine : singleLine.substring(0, maxLength);
    }
}
