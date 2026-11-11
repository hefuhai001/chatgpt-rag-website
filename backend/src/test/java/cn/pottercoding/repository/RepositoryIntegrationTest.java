package cn.pottercoding.repository;

import cn.pottercoding.entity.ChatMessageEntity;
import cn.pottercoding.entity.ChatSessionEntity;
import cn.pottercoding.entity.DocumentEntity;
import cn.pottercoding.entity.RoleEntity;
import cn.pottercoding.entity.UserEntity;
import cn.pottercoding.entity.UserRoleEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Repository 层真实落库验证：用 H2 内存库（@DataJpaTest 默认），不依赖本地 MySQL。
 * 建表改由 Hibernate 的 create-drop 生成，跳过 db/schema.sql（MySQL 专有语法）。
 */
@DataJpaTest(properties = {
        "spring.sql.init.mode=never",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class RepositoryIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChatSessionRepository sessionRepository;

    @Autowired
    private ChatMessageRepository messageRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Test
    void user_saveAndFindByUsername() {
        userRepository.saveAndFlush(user("u-1", "alice"));

        assertThat(userRepository.findByUsername("alice"))
                .isPresent()
                .get()
                .satisfies(user -> {
                    assertThat(user.getId()).isEqualTo("u-1");
                    assertThat(user.getPassword()).startsWith("$2");
                    assertThat(user.isEnabled()).isTrue();
                    assertThat(user.getCreatedAt()).isNotNull();
                    assertThat(user.getUpdatedAt()).isNotNull();
                });
        assertThat(userRepository.existsByUsername("alice")).isTrue();
        assertThat(userRepository.existsByUsername("nobody")).isFalse();
    }

    @Test
    void user_duplicateUsernameIsRejected() {
        userRepository.saveAndFlush(user("u-1", "alice"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(user("u-2", "alice")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sessionAndMessage_roundTrip() {
        sessionRepository.saveAndFlush(session("s-1", "u-1", "保修咨询", 0));

        messageRepository.saveAndFlush(message("m-1", "s-1", "u-1", "user", "保修期多久？"));
        messageRepository.saveAndFlush(message("m-2", "s-1", "u-1", "assistant", "一年"));

        assertThat(sessionRepository.findByUserIdOrderByUpdatedAtDesc("u-1"))
                .singleElement()
                .satisfies(s -> assertThat(s.getTitle()).isEqualTo("保修咨询"));

        List<ChatMessageEntity> messages = messageRepository.findBySessionIdOrderByCreatedAtAscIdAsc("s-1");
        assertThat(messages).hasSize(2);
        assertThat(messages).extracting(ChatMessageEntity::getRole)
                .containsExactlyInAnyOrder("user", "assistant");
        assertThat(messageRepository.countBySessionId("s-1")).isEqualTo(2);
    }

    @Test
    void session_deleteRemovesEntity() {
        sessionRepository.saveAndFlush(session("s-1", "u-1", "标题", 3));

        sessionRepository.deleteById("s-1");

        assertThat(sessionRepository.findById("s-1")).isEmpty();
    }

    @Test
    void document_listIsOrderedByUploadedAtDesc() {
        documentRepository.saveAllAndFlush(List.of(
                document("d-1", "old.pdf", LocalDateTime.of(2026, 1, 1, 10, 0)),
                document("d-2", "new.pdf", LocalDateTime.of(2026, 11, 8, 10, 0)),
                document("d-3", "middle.pdf", LocalDateTime.of(2026, 6, 1, 10, 0))));

        assertThat(documentRepository.findAllByOrderByUploadedAtDesc())
                .extracting(DocumentEntity::getFileName)
                .containsExactly("new.pdf", "middle.pdf", "old.pdf");
    }

    @Test
    void document_findFirstByFileNameAndDelete() {
        documentRepository.saveAllAndFlush(List.of(
                document("d-1", "manual.pdf", LocalDateTime.of(2026, 1, 1, 10, 0)),
                document("d-2", "manual.pdf", LocalDateTime.of(2026, 11, 8, 10, 0))));

        assertThat(documentRepository.findFirstByFileNameOrderByUploadedAtDesc("manual.pdf"))
                .isPresent()
                .get()
                .extracting(DocumentEntity::getId)
                .isEqualTo("d-2");

        documentRepository.deleteByFileName("manual.pdf");

        assertThat(documentRepository.findAll()).isEmpty();
    }

    @Test
    void role_userRole_queries() {
        userRepository.saveAndFlush(user("u-1", "alice"));
        roleRepository.saveAndFlush(role("role-admin", "ADMIN"));
        roleRepository.saveAndFlush(role("role-user", "USER"));
        userRoleRepository.saveAndFlush(new UserRoleEntity("u-1", "role-admin"));

        // 角色判定必须走计数，MySQL 下布尔表达式会返回数字导致类型转换异常
        assertThat(userRoleRepository.countByUserIdAndRoleCode("u-1", "ADMIN")).isEqualTo(1);
        assertThat(userRoleRepository.countByUserIdAndRoleCode("u-1", "USER")).isZero();
        assertThat(userRoleRepository.countUsersByRoleCode("ADMIN")).isEqualTo(1);
        assertThat(userRoleRepository.findRoleCodesByUserId("u-1")).containsExactly("ADMIN");

        assertThat(roleRepository.findByCode("ADMIN")).isPresent();
        assertThat(roleRepository.existsByCode("USER")).isTrue();
        assertThat(roleRepository.findAllByOrderByBuiltInDescCodeAsc())
                .extracting(RoleEntity::getCode)
                .containsExactly("ADMIN", "USER");

        assertThat(userRoleRepository.findAllUserRolePairs()).hasSize(1);
        assertThat(userRoleRepository.findAllUserRolePairs().get(0))
                .containsExactly("u-1", "ADMIN");
    }

    private static RoleEntity role(String id, String code) {
        RoleEntity entity = new RoleEntity();
        entity.setId(id);
        entity.setCode(code);
        entity.setName(code);
        entity.setBuiltIn(true);
        return entity;
    }

    private static UserEntity user(String id, String username) {
        UserEntity entity = new UserEntity();
        entity.setId(id);
        entity.setUsername(username);
        entity.setPassword("$2a$10$abcdefghijklmnopqrstuv");
        entity.setNickname(username);
        entity.setEnabled(true);
        return entity;
    }

    private static ChatSessionEntity session(String id, String userId, String title, int messageCount) {
        ChatSessionEntity entity = new ChatSessionEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setTitle(title);
        entity.setMessageCount(messageCount);
        return entity;
    }

    private static ChatMessageEntity message(String id, String sessionId, String userId,
                                             String role, String content) {
        ChatMessageEntity entity = new ChatMessageEntity();
        entity.setId(id);
        entity.setSessionId(sessionId);
        entity.setUserId(userId);
        entity.setRole(role);
        entity.setContent(content);
        return entity;
    }

    private static DocumentEntity document(String id, String fileName, LocalDateTime uploadedAt) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setFileName(fileName);
        entity.setChunkCount(3);
        entity.setSizeBytes(1024L);
        entity.setUploadedAt(uploadedAt);
        return entity;
    }
}
