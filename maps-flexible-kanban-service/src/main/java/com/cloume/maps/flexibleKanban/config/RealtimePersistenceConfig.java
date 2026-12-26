package com.cloume.maps.flexibleKanban.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 实时流不占数据库连接。页面开着时这条连接会一直挂着，
 * 占满 SQLite 池子后主题接口 500，看板就变成白页。
 */
@Configuration
@ConditionalOnProperty(name = "spring.jpa.open-in-view", matchIfMissing = true)
public class RealtimePersistenceConfig implements WebMvcConfigurer {

    @Bean
    public OpenEntityManagerInViewInterceptor openEntityManagerInViewInterceptor() {
        return new OpenEntityManagerInViewInterceptor();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addWebRequestInterceptor(openEntityManagerInViewInterceptor())
                .excludePathPatterns("/realtime/**");
    }
}
