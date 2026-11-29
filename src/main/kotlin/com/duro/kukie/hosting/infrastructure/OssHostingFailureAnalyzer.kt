package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.global.config.properties.HostingProperties
import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer
import com.duro.kukie.hosting.exception.HostingAnalysisFailedException
import com.duro.kukie.llmmodel.infrastructure.OssChatClient
import com.duro.kukie.llmmodel.infrastructure.OssLlmTarget
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import java.time.Duration

@Component
class OssHostingFailureAnalyzer internal constructor(
    private val client: OssChatClient,
    private val hostingProperties: HostingProperties,
) : HostingModelClient {

    // API 앞 CloudFront 60초 안에 OpenAI 로 넘어갈 시간을 남긴다
    @Autowired
    constructor(
        restClientBuilder: RestClient.Builder,
        hostingProperties: HostingProperties,
        ossLlmProperties: OssLlmProperties,
        target: OssLlmTarget,
    ) : this(OssChatClient(restClientBuilder, target, ossLlmProperties, READ_TIMEOUT), hostingProperties)

    override val name = "oss"

    override val enabled: Boolean
        get() = client.enabled

    override fun analyze(system: String, prompt: String, answer: Answer): String =
        client.complete(
            OssChatClient.Request(
                system = system,
                prompt = prompt,
                schemaName = HostingAnswerFormats.nameOf(answer),
                schema = HostingAnswerFormats.schemaOf(answer),
                reasoningEffort = hostingProperties.analysisEffort,
                maxTokens = MAX_OUTPUT_TOKENS,
            ),
        ) ?: throw HostingAnalysisFailedException()

    companion object {
        private val READ_TIMEOUT: Duration = Duration.ofSeconds(20)

        // 생각 토큰도 여기에 든다
        private const val MAX_OUTPUT_TOKENS = 8000
    }
}
