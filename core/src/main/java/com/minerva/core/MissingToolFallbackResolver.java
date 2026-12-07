package com.minerva.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.resolution.ToolCallbackResolver;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wraps the default tool resolver so that a model calling an unknown or currently hidden tool
 * receives an explanatory tool result instead of an exception that aborts the whole conversation.
 */
@Configuration
public class MissingToolFallbackResolver {
    private static final Logger LOG = LoggerFactory.getLogger(MissingToolFallbackResolver.class);

    /**
     * Decorates every {@link ToolCallbackResolver} bean with {@link #withFallback(ToolCallbackResolver)}.
     *
     * @return the post-processor applying the fallback
     */
    @Bean
    static BeanPostProcessor missingToolFallbackPostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof ToolCallbackResolver resolver && !(bean instanceof FallbackResolver)) {
                    return withFallback(resolver);
                }
                return bean;
            }
        };
    }

    /**
     * Creates a resolver that delegates first and then falls back to a callback reporting the tool as unavailable.
     *
     * @param delegate the resolver to consult first
     * @return the decorated resolver
     */
    static ToolCallbackResolver withFallback(ToolCallbackResolver delegate) {
        return new FallbackResolver(delegate);
    }

    /**
     * Builds a callback that tells the model the requested tool is not available.
     *
     * @param toolName name the model asked for
     * @return a callback whose result is a plain-text explanation
     */
    static ToolCallback unavailable(String toolName) {
        ToolDefinition definition = ToolDefinition.builder()
                .name(toolName)
                .description("Unavailable tool")
                .inputSchema("{\"type\":\"object\",\"properties\":{}}")
                .build();
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public String call(String toolInput) {
                LOG.warn("Model requested unavailable tool '{}'; returning an explanatory result.", toolName);
                return "Error: the tool '" + toolName + "' is not available right now. "
                        + "Continue without it or use one of the tools you have been given.";
            }
        };
    }

    private record FallbackResolver(ToolCallbackResolver delegate) implements ToolCallbackResolver {
        @Override
        public ToolCallback resolve(String toolName) {
            ToolCallback resolved = delegate.resolve(toolName);
            return resolved != null ? resolved : unavailable(toolName);
        }
    }
}
