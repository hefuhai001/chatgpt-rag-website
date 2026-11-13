package cn.pottercoding.config;

import cn.pottercoding.auth.AdminInterceptor;
import cn.pottercoding.auth.AuthInterceptor;
import cn.pottercoding.auth.CurrentUserIdArgumentResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    private final AdminInterceptor adminInterceptor;

    private final CurrentUserIdArgumentResolver currentUserIdArgumentResolver;

    /**
     * 允许跨域的来源白名单，见 application.yml 的 app.cors.allowed-origins。
     * 不接受 "*"：与 allowCredentials(true) 组合会导致任意站点携带凭证访问。
     */
    private final String[] allowedOrigins;

    public WebConfig(AuthInterceptor authInterceptor,
                     AdminInterceptor adminInterceptor,
                     CurrentUserIdArgumentResolver currentUserIdArgumentResolver,
                     @Value("${app.cors.allowed-origins:}") String allowedOrigins) {
        this.authInterceptor = authInterceptor;
        this.adminInterceptor = adminInterceptor;
        this.currentUserIdArgumentResolver = currentUserIdArgumentResolver;
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins.length == 0) {
            // 白名单为空时不注册任何跨域规则：同源部署（Vite 代理 / Nginx 反代）不受影响
            return;
        }
        registry.addMapping("/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE")
                .allowedHeaders("*")
                .exposedHeaders("Content-Type")
                .allowCredentials(true)
                .maxAge(3600);
    }

    /**
     * 接口分两层：
     * <ul>
     *   <li>{@code /api/**}：都要求携带有效令牌（登录、注册除外）</li>
     *   <li>{@code /api/admin/**}：在上面的基础上再要求 ADMIN 角色，拦截器顺序即注册顺序</li>
     * </ul>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/users/login", "/api/users/register");

        registry.addInterceptor(adminInterceptor)
                .addPathPatterns("/api/admin/**");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(currentUserIdArgumentResolver);
    }

    /**
     * SSE 流式回答专用线程池：不占用 Tomcat 请求线程，慢客户端也不会拖垮主线程池。
     */
    @Bean("sseExecutor")
    public ThreadPoolTaskExecutor sseExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(32);
        executor.setQueueCapacity(64);
        executor.setThreadNamePrefix("sse-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        executor.initialize();
        return executor;
    }
}
