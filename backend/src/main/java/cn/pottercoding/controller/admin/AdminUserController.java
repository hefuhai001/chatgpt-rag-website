package cn.pottercoding.controller.admin;

import cn.pottercoding.auth.CurrentUserId;
import cn.pottercoding.model.AdminUserView;
import cn.pottercoding.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 后台 - 用户管理：列表、启用/禁用、角色分配。
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    public List<AdminUserView> list() {
        return adminUserService.list();
    }

    /**
     * 启用 / 禁用：{"enabled": true}
     */
    @PutMapping("/{id}/enabled")
    public AdminUserView setEnabled(@CurrentUserId String operatorId,
                                    @PathVariable String id,
                                    @RequestBody Map<String, Object> body) {
        Object value = body.get("enabled");
        if (!(value instanceof Boolean enabled)) {
            throw new IllegalArgumentException("enabled 必须是布尔值");
        }
        return adminUserService.setEnabled(operatorId, id, enabled);
    }

    /**
     * 全量覆盖角色：{"roles": ["ADMIN","USER"]}
     */
    @PutMapping("/{id}/roles")
    public AdminUserView assignRoles(@CurrentUserId String operatorId,
                                     @PathVariable String id,
                                     @RequestBody Map<String, Object> body) {
        Object value = body.get("roles");
        if (!(value instanceof List<?> raw)) {
            throw new IllegalArgumentException("roles 必须是角色编码数组");
        }
        List<String> codes = raw.stream()
                .filter(item -> item != null && !item.toString().isBlank())
                .map(Object::toString)
                .toList();
        return adminUserService.assignRoles(operatorId, id, codes);
    }
}
