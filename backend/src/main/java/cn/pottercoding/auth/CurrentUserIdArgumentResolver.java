package cn.pottercoding.auth;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 把 {@link AuthInterceptor} 解析出的用户 ID 注入到标注 {@link CurrentUserId} 的参数。
 */
@Component
public class CurrentUserIdArgumentResolver implements HandlerMethodArgumentResolver {

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentUserId.class)
                && String.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Object userId = webRequest.getAttribute(AuthInterceptor.USER_ID_ATTRIBUTE,
                RequestAttributes.SCOPE_REQUEST);
        if (userId == null) {
            // 只有拦截器未生效时才可能走到这里，属于配置错误而非用户输入问题
            throw new IllegalStateException("当前请求缺少登录用户信息，请确认鉴权拦截器已对 /api/** 生效");
        }
        return userId;
    }
}
