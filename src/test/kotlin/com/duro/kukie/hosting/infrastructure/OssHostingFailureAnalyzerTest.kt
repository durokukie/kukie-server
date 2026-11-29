package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.global.config.properties.HostingProperties
import com.duro.kukie.global.config.properties.OssLlmProperties
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModelSettings
import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer
import com.duro.kukie.hosting.exception.HostingAnalysisFailedException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient

class OssHostingFailureAnalyzerTest {

    private val builder = RestClient.builder()
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val settings = InMemorySettings()
    private val properties = OssLlmProperties(baseUrl = "https://pod-8000.proxy.runpod.net/v1", apiKey = "vllm-key", model = "qwen")
    private val analyzer = OssHostingFailureAnalyzer(builder.build(), HostingProperties(), properties, settings)

    @Test
    fun `Chat Completions 로 JSON 답을 요청하고 메시지 내용을 준다`() {
        // given
        server.expect(requestTo("https://pod-8000.proxy.runpod.net/v1/chat/completions"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer vllm-key"))
            .andExpect(jsonPath("$.model").value("qwen"))
            .andExpect(jsonPath("$.messages[0].role").value("system"))
            .andExpect(jsonPath("$.messages[0].content").value("system"))
            .andExpect(jsonPath("$.messages[1].content").value("prompt"))
            .andExpect(jsonPath("$.reasoning_effort").value("medium"))
            .andExpect(jsonPath("$.response_format.json_schema.name").value("start_command"))
            .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
            .andRespond(withSuccess(completion("stop", """{\"start\": \"node index.js\"}"""), MediaType.APPLICATION_JSON))

        // when & then
        analyzer.analyze("system", "prompt", Answer.START) shouldBe """{"start": "node index.js"}"""
        server.verify()
    }

    @Test
    fun `저장된 설정이 있으면 그 주소와 모델로 부른다`() {
        // given
        settings.saved = HostingAnalysisModel(Provider.OSS, "https://other-8000.proxy.runpod.net/v1/", "deepseek")
        server.expect(requestTo("https://other-8000.proxy.runpod.net/v1/chat/completions"))
            .andExpect(jsonPath("$.model").value("deepseek"))
            .andRespond(withSuccess(completion("stop", "{}"), MediaType.APPLICATION_JSON))

        // when & then
        analyzer.analyze("system", "prompt", Answer.CAUSE) shouldBe "{}"
        server.verify()
    }

    @Test
    fun `부르지 못했거나 길이에 걸려 끊긴 답은 실패로 본다`() {
        listOf(
            withStatus(HttpStatus.BAD_GATEWAY),
            withSuccess(completion("length", """{\"cause\": \"x"""), MediaType.APPLICATION_JSON),
            withSuccess(completion("stop", ""), MediaType.APPLICATION_JSON),
        ).forEach { response ->
            // given
            server.reset()
            server.expect(requestTo("https://pod-8000.proxy.runpod.net/v1/chat/completions")).andRespond(response)

            // when & then
            shouldThrow<HostingAnalysisFailedException> { analyzer.analyze("system", "prompt", Answer.CAUSE) }
        }
    }

    @Test
    fun `OPENAI 로 바꿔 두었거나 주소가 없으면 꺼져 있고 부르지 않는다`() {
        // given
        settings.saved = HostingAnalysisModel(Provider.OPENAI)
        val unset = OssHostingFailureAnalyzer(builder.build(), HostingProperties(), OssLlmProperties(), InMemorySettings())

        // when & then
        analyzer.enabled shouldBe false
        unset.enabled shouldBe false
        shouldThrow<HostingAnalysisFailedException> { analyzer.analyze("system", "prompt", Answer.CAUSE) }
    }

    private fun completion(finishReason: String, content: String) =
        """{"choices": [{"finish_reason": "$finishReason", "message": {"role": "assistant", "content": "$content"}}]}"""

    private class InMemorySettings : HostingAnalysisModelSettings {
        var saved: HostingAnalysisModel? = null

        override fun get() = saved

        override fun save(model: HostingAnalysisModel) {
            saved = model
        }

        override fun clear() {
            saved = null
        }
    }
}
