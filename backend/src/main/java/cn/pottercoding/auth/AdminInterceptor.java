package cn.pottercoding.auth;

import cn.pottercoding.service.RoleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 后台接口（{@code /api/admin/**}）的角色校验。
 * <p>
 * 必须注册在 {@link AuthInterceptor} 之后：先由它校验令牌并写入用户 ID，这里再判定是否为管理员。
 */
@Component
@RequiredArgsConstructor
public class AdminInterceptor implements HandlerInterceptor {

    private final RoleService roleService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        Object userId = request.getAttribute(AuthInterceptor.USER_ID_ATTRIBUTE);
        if (userId == null) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "未登录或登录已过期，请重新登录");
            return false;
        }
        if (!roleService.isAdmin(userId.toString())) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "需要管理员权限");
            return false;
        }
        return true;
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"message\":\"" + message + "\"}");
    }
}
