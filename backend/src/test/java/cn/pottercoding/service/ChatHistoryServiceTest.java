package cn.pottercoding.service;

import cn.pottercoding.entity.ChatMessageEntity;
import cn.pottercoding.entity.ChatSessionEntity;
import cn.pottercoding.model.ChatMessage;
import cn.pottercoding.model.ChatSession;
import cn.pottercoding.repository.ChatMessageRepository;
import cn.pottercoding.repository.ChatSessionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatHistoryServiceTest {

    @Mock
    private ChatSessionRepository sessionRepository;

    @Mock
    private ChatMessageRepository messageRepository;

    @Mock
    private UserService userService;

    @InjectMocks
    private ChatHistoryService chatHistoryService;

    @Test
    void createSession_usesDefaultTitle() {
        when(sessionRepository.saveAndFlush(any(ChatSessionEntity.class)))
                .thenAnswer(invocation -> withTimestamps(invocation.getArgument(0)));

        ChatSession session = chatHistoryService.createSession("u-1", "   ");

        assertThat(session.title()).isEqualTo("新会话");
        assertThat(session.userId()).isEqualTo("u-1");
        assertThat(session.messageCount()).isZero();
        assertThat(session.createdAt()).isNotNull();
        verify(userService).requireUser("u-1");
    }

    @Test
    void createSession_truncatesLongTitleTo128() {
        when(sessionRepository.saveAndFlush(any(ChatSessionEntity.class)))
                .thenAnswer(invocation -> withTimestamps(invocation.getArgument(0)));

        ChatSession session = chatHistoryService.createSession("u-1", "标".repeat(200));

        assertThat(session.title()).hasSize(128);
    }

    @Test
    void appendMessage_firstUserMessage_setsTitleAndIncrementsCount() {
        ChatSessionEntity session = session(0);
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session));
        when(messageRepository.save(any(ChatMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ChatMessage message = chatHistoryService.appendMessage(
                "s-1", "u-1", ChatHistoryService.ROLE_USER, "如何申请退款？", null);

        assertThat(message.role()).isEqualTo("user");
        assertThat(session.getMessageCount()).isEqualTo(1);
        assertThat(session.getTitle()).isEqualTo("如何申请退款？");
    }

    @Test
    void appendMessage_assistantMessage_keepsTitle() {
        ChatSessionEntity session = session(1);
        session.setTitle("已有标题");
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session));
        when(messageRepository.save(any(ChatMessageEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        chatHistoryService.appendMessage(
                "s-1", "u-1", ChatHistoryService.ROLE_ASSISTANT, "这是回答", "[]");

        assertThat(session.getMessageCount()).isEqualTo(2);
        assertThat(session.getTitle()).isEqualTo("已有标题");
    }

    @Test
    void appendMessage_rejectsBlankContent() {
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session(0)));

        assertThatThrownBy(() -> chatHistoryService.appendMessage(
                "s-1", "u-1", ChatHistoryService.ROLE_USER, "  ", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("消息内容不能为空");
        verify(messageRepository, never()).save(any());
    }

    @Test
    void appendMessage_rejectsUnknownSession() {
        when(sessionRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chatHistoryService.appendMessage(
                "missing", "u-1", ChatHistoryService.ROLE_USER, "你好", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("会话不存在");
    }

    @Test
    void listMessages_rejectsUnknownSession() {
        when(sessionRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chatHistoryService.listMessages("missing", "u-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("会话不存在");
    }

    @Test
    void listMessages_rejectsOtherUsersSession() {
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session(1)));

        assertThatThrownBy(() -> chatHistoryService.listMessages("s-1", "u-2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("无权访问该会话");
        verify(messageRepository, never()).findBySessionIdOrderByCreatedAtAscIdAsc(anyString());
    }

    @Test
    void listMessages_mapsEntities() {
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session(1)));
        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setId("m-1");
        entity.setSessionId("s-1");
        entity.setUserId("u-1");
        entity.setRole("user");
        entity.setContent("你好");
        entity.setCreatedAt(LocalDateTime.now());
        when(messageRepository.findBySessionIdOrderByCreatedAtAscIdAsc("s-1"))
                .thenReturn(List.of(entity));

        List<ChatMessage> messages = chatHistoryService.listMessages("s-1", "u-1");

        assertThat(messages).singleElement().satisfies(m -> {
            assertThat(m.id()).isEqualTo("m-1");
            assertThat(m.content()).isEqualTo("你好");
            assertThat(m.createdAt()).isNotNull();
        });
    }

    @Test
    void listSessions_mapsEntities() {
        when(sessionRepository.findByUserIdOrderByUpdatedAtDesc("u-1")).thenReturn(List.of(session(3)));

        List<ChatSession> sessions = chatHistoryService.listSessions("u-1");

        assertThat(sessions).singleElement()
                .satisfies(s -> assertThat(s.messageCount()).isEqualTo(3));
    }

    @Test
    void deleteSession_rejectsUnknownSession() {
        when(sessionRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> chatHistoryService.deleteSession("missing", "u-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("会话不存在");
        verify(sessionRepository, never()).deleteById(anyString());
    }

    @Test
    void deleteSession_rejectsOtherUsersSession() {
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session(0)));

        assertThatThrownBy(() -> chatHistoryService.deleteSession("s-1", "u-2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("无权访问该会话");
        verify(sessionRepository, never()).deleteById(anyString());
    }

    @Test
    void deleteSession_deletesOwnSession() {
        when(sessionRepository.findById("s-1")).thenReturn(Optional.of(session(0)));

        chatHistoryService.deleteSession("s-1", "u-1");

        verify(sessionRepository).deleteById("s-1");
    }

    private static ChatSessionEntity session(int messageCount) {
        ChatSessionEntity entity = withTimestamps(new ChatSessionEntity());
        entity.setId("s-1");
        entity.setUserId("u-1");
        entity.setTitle("新会话");
        entity.setMessageCount(messageCount);
        return entity;
    }

    private static ChatSessionEntity withTimestamps(ChatSessionEntity entity) {
        entity.setCreatedAt(LocalDateTime.now());
        entity.setUpdatedAt(LocalDateTime.now());
        return entity;
    }
}
