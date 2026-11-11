package cn.pottercoding.controller.admin;

import cn.pottercoding.model.RoleInfo;
import cn.pottercoding.service.RoleService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 后台 - 角色管理。整个 {@code /api/admin/**} 由 {@code AdminInterceptor} 校验 ADMIN 角色。
 */
@RestController
@RequestMapping("/api/admin/roles")
@RequiredArgsConstructor
public class AdminRoleController {

    private final RoleService roleService;

    @GetMapping
    public List<RoleInfo> list() {
        return roleService.list();
    }

    /**
     * 新建角色：{"code":"EDITOR","name":"编辑","description":"可选"}
     */
    @PostMapping
    public RoleInfo create(@RequestBody Map<String, Object> body) {
        return roleService.create(
                asText(body.get("code")),
                asText(body.get("name")),
                asText(body.get("description")));
    }

    /**
     * 修改角色名称与说明（编码不允许改，避免权限判断失效）
     */
    @PutMapping("/{id}")
    public RoleInfo update(@PathVariable String id, @RequestBody Map<String, Object> body) {
        return roleService.update(id, asText(body.get("name")), asText(body.get("description")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable String id) {
        roleService.delete(id);
        return ResponseEntity.ok(Map.of("message", "已删除"));
    }

    private static String asText(Object value) {
        return value == null ? null : value.toString();
    }
}
