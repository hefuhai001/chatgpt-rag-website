package cn.pottercoding.service;

import cn.pottercoding.entity.RoleEntity;
import cn.pottercoding.model.RoleInfo;
import cn.pottercoding.repository.RoleRepository;
import cn.pottercoding.repository.UserRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 角色查询与维护。
 * <p>
 * 内置角色（{@code built_in=1}）由 {@code db/schema.sql} 幂等写入，不允许删除；
 * 自定义角色可以新增、改名、删除。
 */
@Service
@RequiredArgsConstructor
public class RoleService {

    /**
     * 后台管理员角色编码
     */
    public static final String ADMIN_CODE = "ADMIN";

    /**
     * 普通用户角色编码
     */
    public static final String USER_CODE = "USER";

    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,31}$");

    private static final int NAME_MAX_LENGTH = 64;
    private static final int DESCRIPTION_MAX_LENGTH = 255;

    private final RoleRepository roleRepository;

    private final UserRoleRepository userRoleRepository;

    @Transactional(readOnly = true)
    public List<RoleInfo> list() {
        return roleRepository.findAllByOrderByBuiltInDescCodeAsc().stream()
                .map(role -> role.toModel((int) userRoleRepository.countByIdRoleId(role.getId())))
                .toList();
    }

    @Transactional
    public RoleInfo create(String code, String name, String description) {
        String normalizedCode = normalizeCode(code);
        if (roleRepository.existsByCode(normalizedCode)) {
            throw new IllegalArgumentException("角色编码已存在：" + normalizedCode);
        }
        RoleEntity role = new RoleEntity();
        role.setId(UUID.randomUUID().toString());
        role.setCode(normalizedCode);
        role.setName(requireText(name, "角色名称不能为空", NAME_MAX_LENGTH));
        role.setDescription(optionalText(description, DESCRIPTION_MAX_LENGTH));
        role.setBuiltIn(false);
        return roleRepository.saveAndFlush(role).toModel(0);
    }

    @Transactional
    public RoleInfo update(String id, String name, String description) {
        RoleEntity role = requireRole(id);
        role.setName(requireText(name, "角色名称不能为空", NAME_MAX_LENGTH));
        role.setDescription(optionalText(description, DESCRIPTION_MAX_LENGTH));
        return role.toModel((int) userRoleRepository.countByIdRoleId(role.getId()));
    }

    @Transactional
    public void delete(String id) {
        RoleEntity role = requireRole(id);
        if (role.isBuiltIn()) {
            throw new IllegalArgumentException("内置角色不允许删除：" + role.getCode());
        }
        long users = userRoleRepository.countByIdRoleId(id);
        if (users > 0) {
            throw new IllegalArgumentException("该角色仍关联 " + users + " 个用户，请先解除关联");
        }
        roleRepository.delete(role);
    }

    /**
     * 校验并规范化角色编码：统一大写，只允许字母、数字、下划线
     */
    public String normalizeCode(String code) {
        String raw = requireText(code, "角色编码不能为空", 32).trim().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(raw).matches()) {
            throw new IllegalArgumentException("角色编码需以字母开头，只能包含大写字母、数字与下划线，长度 2~32");
        }
        return raw;
    }

    /**
     * 用户的角色编码，按编码排序保证输出稳定
     */
    @Transactional(readOnly = true)
    public List<String> roleCodesOf(String userId) {
        return userRoleRepository.findAllByIdUserId(userId).stream()
                .map(link -> link.getRole().getCode())
                .sorted()
                .toList();
    }

    @Transactional(readOnly = true)
    public boolean isAdmin(String userId) {
        return userId != null && !userId.isBlank()
                && userRoleRepository.existsByIdUserIdAndRoleCode(userId, ADMIN_CODE);
    }

    /**
     * 按编码查角色，编码不存在时抛业务异常
     */
    @Transactional(readOnly = true)
    public RoleEntity requireByCode(String code) {
        return roleRepository.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在：" + code));
    }

    private RoleEntity requireRole(String id) {
        return roleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在：" + id));
    }

    private static String requireText(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException("内容长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }

    private static String optionalText(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new IllegalArgumentException("内容长度不能超过 " + maxLength + " 个字符");
        }
        return trimmed;
    }
}
