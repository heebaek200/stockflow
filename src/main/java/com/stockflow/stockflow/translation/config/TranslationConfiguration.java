package com.stockflow.stockflow.translation.config;

import com.stockflow.stockflow._core.ai.AiBudgetHttpTransport;
import com.stockflow.stockflow.translation.provider.*;
import com.stockflow.stockflow.translation.service.TranslationResultValidator;
import java.time.Duration;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods=false)
@EnableConfigurationProperties(TranslationSettings.class)
public class TranslationConfiguration {
    @Bean("translationExecutor")
    @ConditionalOnProperty(prefix="stockflow.translation",name="enabled",havingValue="true")
    ThreadPoolTaskExecutor translationExecutor(TranslationSettings settings,@Value("${stockflow.ai.timeout}") Duration timeout) {
        Duration required=timeout.multipliedBy(settings.maxAttempts()).plus(settings.retryBackoff().multipliedBy(settings.maxAttempts()-1));
        if(settings.leaseDuration().compareTo(required)<=0) throw new IllegalArgumentException("번역 임대는 전체 요청 제한 시간과 재시도 대기보다 길어야 합니다.");
        var executor=new ThreadPoolTaskExecutor(); executor.setCorePoolSize(settings.workers()); executor.setMaxPoolSize(settings.workers());
        executor.setThreadNamePrefix("translation-"); return executor;
    }
    @Bean
    @ConditionalOnProperty(value={"stockflow.translation.enabled","stockflow.ai.enabled"},havingValue="true")
    TranslationProvider translationProvider(AiBudgetHttpTransport transport,TranslationResultValidator validator,
            @Value("${stockflow.ai.api-key}") String key,@Value("${stockflow.ai.model}") String model,@Value("${stockflow.ai.timeout}") Duration timeout) {
        var options=OpenAiChatOptions.builder().baseUrl("https://generativelanguage.googleapis.com/v1beta/openai/")
                .apiKey(key).model(model).timeout(timeout).maxRetries(0)
                .responseFormat(OpenAiChatModel.ResponseFormat.builder().jsonSchema(SpringAiTranslationProvider.SCHEMA).strict(true).build()).build();
        var chat=ChatClient.create(OpenAiChatModel.builder().options(options)
                .httpClientBuilderCustomizer(builder -> builder.interceptor(chain -> SpringAiTranslationProvider.send(transport,chain.request()))).build());
        return new SpringAiTranslationProvider(chat,validator);
    }
}
