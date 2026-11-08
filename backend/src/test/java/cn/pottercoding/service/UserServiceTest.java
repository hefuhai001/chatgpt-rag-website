package cn.pottercoding.service;

import cn.pottercoding.entity.UserEntity;
import cn.pottercoding.model.UserProfile;
import cn.pottercoding.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private UserService userService;

    @Test
    void register_storesBcryptHashAndReturnsProfile() {
        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(userRepository.saveAndFlush(any(UserEntity.class))).thenAnswer(invocation -> {
            UserEntity entity = invocation.getArgument(0);
            entity.setCreatedAt(LocalDateTime.now());
            entity.setUpdatedAt(LocalDateTime.now());
            return entity;
        });

        UserProfile profile = userService.register("alice", "123456", "爱丽丝");

        assertThat(profile.username()).isEqualTo("alice");
        assertThat(profile.nickname()).isEqualTo("爱丽丝");
        assertThat(profile.enabled()).isTrue();
        assertThat(profile.createdAt()).isNotNull();

        ArgumentCaptor<UserEntity> captor = ArgumentCaptor.forClass(UserEntity.class);
        verify(userRepository).saveAndFlush(captor.capture());
        String stored = captor.getValue().getPassword();
        assertThat(stored).startsWith("$2");
        assertThat(stored).isNotEqualTo("123456");
        assertThat(new BCryptPasswordEncoder().matches("123456", stored)).isTrue();
    }

    @Test
    void register_usesUsernameAsNicknameWhenBlank() {
        when(userRepository.existsByUsername("bob")).thenReturn(false);
        when(userRepository.saveAndFlush(any(UserEntity.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserProfile profile = userService.register("bob", "123456", "  ");

        assertThat(profile.nickname()).isEqualTo("bob");
    }

    @Test
    void register_rejectsDuplicateUsername() {
        when(userRepository.existsByUsername("alice")).thenReturn(true);

        assertThatThrownBy(() -> userService.register("alice", "123456", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户名已存在");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void register_rejectsTooShortPassword() {
        assertThatThrownBy(() -> userService.register("alice", "123", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("密码长度");
    }

    @Test
    void register_rejectsTooShortUsername() {
        assertThatThrownBy(() -> userService.register("ab", "123456", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户名长度");
    }

    @Test
    void register_rejectsBlankUsername() {
        assertThatThrownBy(() -> userService.register("  ", "123456", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户名不能为空");
    }

    @Test
    void login_succeedsWithCorrectPassword() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user("alice", "123456", true)));

        UserProfile profile = userService.login("alice", "123456");

        assertThat(profile.username()).isEqualTo("alice");
    }

    @Test
    void login_rejectsWrongPassword() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user("alice", "123456", true)));

        assertThatThrownBy(() -> userService.login("alice", "wrong-password"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户名或密码错误");
    }

    @Test
    void login_rejectsUnknownUsername() {
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.login("nobody", "123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户名或密码错误");
    }

    @Test
    void login_rejectsDisabledAccount() {
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user("alice", "123456", false)));

        assertThatThrownBy(() -> userService.login("alice", "123456"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("禁用");
    }

    @Test
    void get_rejectsUnknownId() {
        when(userRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.get("missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户不存在");
    }

    @Test
    void requireUser_rejectsBlankId() {
        assertThatThrownBy(() -> userService.requireUser(" "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("用户 ID 不能为空");
    }

    private static UserEntity user(String username, String rawPassword, boolean enabled) {
        UserEntity entity = new UserEntity();
        entity.setId("u-1");
        entity.setUsername(username);
        entity.setPassword(new BCryptPasswordEncoder().encode(rawPassword));
        entity.setNickname(username);
        entity.setEnabled(enabled);
        entity.setCreatedAt(LocalDateTime.now());
        entity.setUpdatedAt(LocalDateTime.now());
        return entity;
    }
}
