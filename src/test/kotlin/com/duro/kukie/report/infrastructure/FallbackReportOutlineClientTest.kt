package com.duro.kukie.report.infrastructure

import com.duro.kukie.report.application.port.out.ReportOutline
import com.duro.kukie.report.application.port.out.ReportOutlineClient
import com.duro.kukie.report.application.port.out.ReportSource
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.junit5.MockKExtension
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith

@ExtendWith(MockKExtension::class)
class FallbackReportOutlineClientTest {

    @MockK
    private lateinit var oss: OssReportOutlineClient

    @MockK
    private lateinit var primary: ReportOutlineClient

    private val client by lazy { FallbackReportOutlineClient(oss, primary) }
    private val source = mockk<ReportSource>()
    private val ossOutline = ReportOutline("oss", emptyList())
    private val primaryOutline = ReportOutline("primary", emptyList())

    @Test
    fun `오픈소스 모델이 켜져 있으면 그 모델이 정리한다`() {
        // given
        every { oss.enabled } returns true
        every { oss.outline(source) } returns ossOutline

        // when & then
        client.outline(source) shouldBe ossOutline
        verify(exactly = 0) { primary.outline(any()) }
    }

    @Test
    fun `오픈소스 모델이 답하지 못하면 원래 모델이 정리한다`() {
        // given
        every { oss.enabled } returns true
        every { oss.outline(source) } returns null
        every { primary.outline(source) } returns primaryOutline

        // when & then
        client.outline(source) shouldBe primaryOutline
    }

    @Test
    fun `오픈소스 모델이 꺼져 있으면 부르지 않고 원래 모델이 정리한다`() {
        // given
        every { oss.enabled } returns false
        every { primary.outline(source) } returns primaryOutline

        // when & then
        client.outline(source) shouldBe primaryOutline
        verify(exactly = 0) { oss.outline(any()) }
    }
}
