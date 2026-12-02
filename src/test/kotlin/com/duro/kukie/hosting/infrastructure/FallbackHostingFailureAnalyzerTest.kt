package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer
import com.duro.kukie.hosting.exception.HostingAnalysisFailedException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.junit5.MockKExtension
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(MockKExtension::class)
class FallbackHostingFailureAnalyzerTest {

    @MockK
    private lateinit var oss: OssHostingFailureAnalyzer

    @MockK
    private lateinit var openAi: OpenAiHostingFailureAnalyzer

    private val analyzer by lazy { FallbackHostingFailureAnalyzer(oss, openAi) }

    @Test
    fun `오픈소스 모델이 켜져 있으면 그 모델이 답한다`() {
        // given
        stub(ossEnabled = true, openAiEnabled = true)
        every { oss.analyze("s", "p", Answer.CAUSE) } returns "oss"

        // when & then
        analyzer.analyze("s", "p", Answer.CAUSE) shouldBe "oss"
        verify(exactly = 0) { openAi.analyze(any(), any(), any()) }
    }

    @Test
    fun `오픈소스 모델이 답하지 못하면 OpenAI 가 답한다`() {
        // given
        stub(ossEnabled = true, openAiEnabled = true)
        every { oss.analyze("s", "p", Answer.START) } throws HostingAnalysisFailedException()
        every { openAi.analyze("s", "p", Answer.START) } returns "openai"

        // when & then
        analyzer.analyze("s", "p", Answer.START) shouldBe "openai"
    }

    @Test
    fun `오픈소스 모델이 꺼져 있으면 바로 OpenAI 가 답한다`() {
        // given
        stub(ossEnabled = false, openAiEnabled = true)
        every { openAi.analyze("s", "p", Answer.CAUSE) } returns "openai"

        // when & then
        analyzer.analyze("s", "p", Answer.CAUSE) shouldBe "openai"
        verify(exactly = 0) { oss.analyze(any(), any(), any()) }
    }

    @Test
    fun `모두 실패하거나 쓸 수 있는 모델이 없으면 실패한다`() {
        // given
        stub(ossEnabled = true, openAiEnabled = true)
        every { oss.analyze(any(), any(), any()) } throws HostingAnalysisFailedException()
        every { openAi.analyze(any(), any(), any()) } throws HostingAnalysisFailedException()

        // when & then
        shouldThrow<HostingAnalysisFailedException> { analyzer.analyze("s", "p", Answer.CAUSE) }
        stub(ossEnabled = false, openAiEnabled = false)
        analyzer.enabled shouldBe false
        shouldThrow<HostingAnalysisFailedException> { analyzer.analyze("s", "p", Answer.CAUSE) }
    }

    private fun stub(ossEnabled: Boolean, openAiEnabled: Boolean) {
        every { oss.enabled } returns ossEnabled
        every { oss.name } returns "oss"
        every { openAi.enabled } returns openAiEnabled
        every { openAi.name } returns "openai"
    }
}
