package cn.pottercoding.repository;

import cn.pottercoding.entity.ChatMessageEntity;
import cn.pottercoding.entity.ChatSessionEntity;
import cn.pottercoding.entity.DocumentEntity;
import cn.pottercoding.entity.KnowledgeBaseEntity;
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
    private KnowledgeBaseRepository knowledgeBaseRepository;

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
    void knowledgeBase_roundTripAndUniqueName() {
        knowledgeBaseRepository.saveAndFlush(kb("kb-1", "产品手册", "kb_1"));

        assertThat(knowledgeBaseRepository.existsByName("产品手册")).isTrue();
        assertThat(knowledgeBaseRepository.existsByCollectionName("kb_1")).isTrue();
        assertThat(knowledgeBaseRepository.findAllByOrderByNameAsc())
                .singleElement()
                .satisfies(entity -> {
                    assertThat(entity.getEmbeddingModel()).isEqualTo("text-embedding-v4");
                    assertThat(entity.getVectorDim()).isEqualTo(1024);
                    assertThat(entity.getCreatedAt()).isNotNull();
                });

        assertThatThrownBy(() -> knowledgeBaseRepository.saveAndFlush(kb("kb-2", "产品手册", "kb_2")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void document_listIsOrderedByUploadedAtDesc() {
        documentRepository.saveAllAndFlush(List.of(
                document("d-1", "kb-1", "old.pdf", LocalDateTime.of(2026, 1, 1, 10, 0)),
                document("d-2", "kb-1", "new.pdf", LocalDateTime.of(2026, 11, 8, 10, 0)),
                document("d-3", "kb-1", "middle.pdf", LocalDateTime.of(2026, 6, 1, 10, 0))));

        assertThat(documentRepository.findByKbIdOrderByUploadedAtDesc("kb-1"))
                .extracting(DocumentEntity::getFileName)
                .containsExactly("new.pdf", "middle.pdf", "old.pdf");
        assertThat(documentRepository.countByKbId("kb-1")).isEqualTo(3);
    }

    @Test
    void document_findFirstByFileNameWithinKnowledgeBaseAndDelete() {
        documentRepository.saveAllAndFlush(List.of(
                document("d-1", "kb-1", "manual.pdf", LocalDateTime.of(2026, 1, 1, 10, 0)),
                document("d-2", "kb-1", "manual.pdf", LocalDateTime.of(2026, 11, 8, 10, 0)),
                document("d-3", "kb-2", "manual.pdf", LocalDateTime.of(2026, 11, 9, 10, 0))));

        // 同名文件在不同知识库互不影响，覆盖语义只在库内生效
        assertThat(documentRepository.findFirstByKbIdAndFileNameOrderByUploadedAtDesc("kb-1", "manual.pdf"))
                .isPresent()
                .get()
                .extracting(DocumentEntity::getId)
                .isEqualTo("d-2");

        documentRepository.deleteByKbId("kb-1");

        assertThat(documentRepository.findAll())
                .singleElement()
                .extracting(DocumentEntity::getKbId)
                .isEqualTo("kb-2");
    }

    @Test
    void role_userRole_queries() {
        userRepository.saveAndFlush(user("u-1", "alice"));
        RoleEntity admin = roleRepository.saveAndFlush(role("role-admin", "ADMIN"));
        roleRepository.saveAndFlush(role("role-user", "USER"));
        userRoleRepository.saveAndFlush(new UserRoleEntity("u-1", admin));

        // 派生查询：exists / count / findBy 都通过 role 对象导航
        assertThat(userRoleRepository.existsByIdUserIdAndRoleCode("u-1", "ADMIN")).isTrue();
        assertThat(userRoleRepository.existsByIdUserIdAndRoleCode("u-1", "USER")).isFalse();
        assertThat(userRoleRepository.countByRoleCode("ADMIN")).isEqualTo(1);
        assertThat(userRoleRepository.countByIdRoleId("role-admin")).isEqualTo(1);
        assertThat(userRoleRepository.countByIdRoleId("role-user")).isZero();

        assertThat(userRoleRepository.findAllByIdUserId("u-1"))
                .singleElement()
                .satisfies(link -> assertThat(link.getRole().getCode()).isEqualTo("ADMIN"));

        assertThat(roleRepository.findByCode("ADMIN")).isPresent();
        assertThat(roleRepository.existsByCode("USER")).isTrue();
        assertThat(roleRepository.findAllByOrderByBuiltInDescCodeAsc())
                .extracting(RoleEntity::getCode)
                .containsExactly("ADMIN", "USER");

        assertThat(userRoleRepository.findAll())
                .singleElement()
                .satisfies(link -> {
                    assertThat(link.getId().getUserId()).isEqualTo("u-1");
                    assertThat(link.getRole().getCode()).isEqualTo("ADMIN");
                });
    }

    @Test
    void userRole_deleteThenRegrantSameRole() {
        userRepository.saveAndFlush(user("u-1", "alice"));
        RoleEntity admin = roleRepository.saveAndFlush(role("role-admin", "ADMIN"));
        userRoleRepository.saveAndFlush(new UserRoleEntity("u-1", admin));

        // 模拟 AdminUserService.assignRoles 的真实流程：删旧关联后立刻插同一角色，
        // 中间不手动 flush，由事务提交时的刷新顺序决定是否撞联合主键
        userRoleRepository.deleteByIdUserId("u-1");
        userRoleRepository.save(new UserRoleEntity("u-1", admin));
        userRoleRepository.flush();

        assertThat(userRoleRepository.countByRoleCode("ADMIN")).isEqualTo(1);
        assertThat(userRoleRepository.existsByIdUserIdAndRoleCode("u-1", "ADMIN")).isTrue();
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

    private static KnowledgeBaseEntity kb(String id, String name, String collectionName) {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(id);
        entity.setName(name);
        entity.setCollectionName(collectionName);
        entity.setEmbeddingModel("text-embedding-v4");
        entity.setVectorDim(1024);
        entity.setDescription("");
        entity.setDocCount(0);
        return entity;
    }

    private static DocumentEntity document(String id, String kbId, String fileName, LocalDateTime uploadedAt) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setKbId(kbId);
        entity.setFileName(fileName);
        entity.setChunkCount(3);
        entity.setSizeBytes(1024L);
        entity.setUploadedAt(uploadedAt);
        return entity;
    }
}
