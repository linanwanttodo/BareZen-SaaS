package com.barezen.saas.common.web.autoconfigure;

import com.barezen.saas.common.web.error.GlobalExceptionHandler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 统一 Web 基础设施自动配置。
 *
 * <p>服务引入 barezen-common-web 后自动获得统一异常处理，不需要在各服务重复声明。</p>
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BareZenWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler barezenGlobalExceptionHandler() {
        return new GlobalExceptionHandler();
    }
}
