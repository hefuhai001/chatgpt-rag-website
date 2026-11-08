package cn.pottercoding.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 注入当前登录用户 ID（由 {@link AuthInterceptor} 从 Authorization 头解析）。
 * 使用该注解后，接口不再信任请求体里的 userId。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentUserId {
}
