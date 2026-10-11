package com.leisure.mianshiya.config;

import com.leisure.mianshiya.blackfilter.BlackIpFilter;
import com.leisure.mianshiya.blackfilter.IpBlacklist;
import com.leisure.mianshiya.utils.ClientIpResolver;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * 黑名单过滤器的注册。
 * <p>
 * 原来用 @WebFilter + @ServletComponentScan：实例由 Servlet 容器创建，Spring 注不进依赖，
 * 「哪些代理可信」这条配置就没法传给过滤器，所以改由 Spring 注册。
 */
@Configuration
public class BlackIpFilterConfig {

    @Bean
    public FilterRegistrationBean<BlackIpFilter> blackIpFilterRegistration(ClientIpResolver clientIpResolver,
                                                                          IpBlacklist ipBlacklist) {
        FilterRegistrationBean<BlackIpFilter> registration =
                new FilterRegistrationBean<>(new BlackIpFilter(clientIpResolver, ipBlacklist));
        registration.setName("blackIpFilter");
        registration.addUrlPatterns("/*");
        // 排在最前面：被拉黑的来源不该再往下走限流、缓存和数据库
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }
}
