package com.duro.kukie.report.infrastructure

import com.duro.kukie.global.config.properties.AnthropicProperties
import com.duro.kukie.global.config.properties.OpenAiProperties
import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.global.config.properties.ReportProperties
import com.duro.kukie.llmmodel.infrastructure.OssChatClient
import com.duro.kukie.llmmodel.infrastructure.OssLlmTarget
import com.duro.kukie.report.application.port.out.ReportOutlineClient
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestClient
import tools.jackson.databind.ObjectMapper
import java.time.Duration

@Configuration
class ReportOutlineClientConfig {

    /** 오픈소스 모델이 켜져 있으면 먼저 묻는다. 원래 모델은 Claude 키가 있으면 Claude, 없으면 OpenAI. 다 없으면 AI 없이 만든다. */
    @Bean
    fun reportOutlineClient(
        anthropicProperties: AnthropicProperties,
        openAiProperties: OpenAiProperties,
        ossLlmProperties: OssLlmProperties,
        ossLlmTarget: OssLlmTarget,
        reportProperties: ReportProperties,
        restClientBuilder: RestClient.Builder,
        objectMapper: ObjectMapper,
    ): ReportOutlineClient {
        val primary = if (anthropicProperties.enabled) {
            ClaudeReportOutlineClient(anthropicProperties, reportProperties, objectMapper)
        } else {
            OpenAiReportOutlineClient(restClientBuilder.clone(), openAiProperties, reportProperties, objectMapper)
        }
        val oss = OssReportOutlineClient(
            OssChatClient(restClientBuilder.clone(), ossLlmTarget, ossLlmProperties, OSS_READ_TIMEOUT),
            reportProperties,
            objectMapper,
        )
        return FallbackReportOutlineClient(oss, primary)
    }

    companion object {
        // 원래 모델(최대 3분)까지 합쳐도 멈춘 보고서로 보는 10분보다 짧게
        private val OSS_READ_TIMEOUT: Duration = Duration.ofMinutes(2)
    }
}
