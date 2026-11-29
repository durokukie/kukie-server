package com.duro.kukie.hosting

import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModelSettings
import com.duro.kukie.support.IntegrationTest
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.put

class HostingAnalysisModelIntegrationTest : IntegrationTest() {

    @Autowired
    private lateinit var settings: HostingAnalysisModelSettings

    @Test
    fun `오픈소스 모델로 바꾸면 저장하고 바로 그 설정을 준다`() {
        // when & then
        mockMvc.put(URL) {
            internalToken()
            contentType = MediaType.APPLICATION_JSON
            content = mapOf("provider" to "OSS", "baseUrl" to "https://pod-8000.proxy.runpod.net/v1", "model" to "qwen").toJson()
        }.andExpect {
            status { isOk() }
            jsonPath("$.provider") { value("OSS") }
            jsonPath("$.baseUrl") { value("https://pod-8000.proxy.runpod.net/v1") }
            jsonPath("$.model") { value("qwen") }
            jsonPath("$.source") { value("SAVED") }
        }
        settings.get()!!.provider shouldBe Provider.OSS

        mockMvc.get(URL) { internalToken() }.andExpect {
            status { isOk() }
            jsonPath("$.model") { value("qwen") }
        }
    }

    @Test
    fun `되돌리면 저장한 값을 지우고 환경 변수 설정을 준다`() {
        // given
        mockMvc.put(URL) {
            internalToken()
            contentType = MediaType.APPLICATION_JSON
            content = mapOf("provider" to "OPENAI").toJson()
        }.andExpect { status { isOk() } }

        // when & then
        mockMvc.delete(URL) { internalToken() }.andExpect {
            status { isOk() }
            jsonPath("$.provider") { value("OPENAI") }
            jsonPath("$.source") { value("DEFAULT") }
        }
        settings.get() shouldBe null
    }

    @Test
    fun `https 주소나 모델 이름 없이 오픈소스 모델로 바꿀 수 없다`() {
        listOf(
            mapOf("provider" to "OSS", "baseUrl" to "http://pod-8000.proxy.runpod.net/v1", "model" to "qwen"),
            mapOf("provider" to "OSS", "baseUrl" to "https://pod-8000.proxy.runpod.net/v1"),
            mapOf("provider" to "GEMINI"),
        ).forEach { body ->
            // when & then
            mockMvc.put(URL) {
                internalToken()
                contentType = MediaType.APPLICATION_JSON
                content = body.toJson()
            }.andExpect { status { isBadRequest() } }
        }
        settings.get() shouldBe null
    }

    @Test
    fun `내부 토큰이 없으면 바꿀 수 없다`() {
        // when & then
        mockMvc.put(URL) {
            contentType = MediaType.APPLICATION_JSON
            content = mapOf("provider" to "OPENAI").toJson()
        }.andExpect { status { isUnauthorized() } }
    }

    companion object {
        private const val URL = "/internal/hosting/analysis-model"
    }
}
