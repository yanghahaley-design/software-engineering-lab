package com.bank.digital_bank.common;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 配置：注册登录拦截器、跨域配置、静态前端托管和密码加密器。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    /**
     * 前端静态资源目录。为空表示不托管（生产环境由 Nginx 托管）。
     * 本地联调时在 application-dev.properties 里指向 ../../frontend/，
     * 这样浏览器直接访问 http://localhost:8081/ 就能用同一套接口，不会跨域。
     */
    @Value("${app.web.frontend-dir:}")
    private String frontendDir;

    public WebConfig(AuthInterceptor authInterceptor) {
        this.authInterceptor = authInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                // 登录接口和前端兼容层的登录入口都要放行
                .excludePathPatterns("/api/auth/**", "/api/login");
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // 方便本地前端（8090）调用后端（8081）
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*");
    }

    /**
     * 托管前端静态页（只在配置了 app.web.frontend-dir 时生效）。
     * 只映射前端真正会用到的文件，避免把 /swagger-ui 等路径也接管过去。
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if (frontendDir == null || frontendDir.isBlank()) {
            return;
        }
        String location = frontendDir.endsWith("/") ? frontendDir : frontendDir + "/";
        registry.addResourceHandler("/index.html", "/app.js", "/demo-api.js", "/styles.css", "/favicon.ico")
                .addResourceLocations(location);
    }

    /**
     * 访问根路径时转发到前端首页：静态资源处理器不处理 "/"，需要显式转发一次。
     */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        if (frontendDir != null && !frontendDir.isBlank()) {
            registry.addViewController("/").setViewName("forward:/index.html");
        }
    }

    /**
     * BCrypt 会自动加盐，同样的明文每次加密结果都不同。
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
