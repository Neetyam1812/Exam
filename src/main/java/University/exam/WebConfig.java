package University.exam;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import University.exam.interceptor.ActiveSessionInterceptor;
import University.exam.interceptor.SessionValidityInterceptor;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Autowired
    private ActiveSessionInterceptor activeSessionInterceptor;

    @Autowired
    private SessionValidityInterceptor sessionValidityInterceptor;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Existing storage mapping retained; changing storage needs a separate migration.
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:C:/uploads/");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(sessionValidityInterceptor)
                .addPathPatterns("/student/**", "/api/**")
                .order(-10);
        registry.addInterceptor(activeSessionInterceptor)
                .addPathPatterns("/student/**", "/api/**")
                .excludePathPatterns("/static/**", "/css/**", "/js/**", "/images/**");
    }
}
