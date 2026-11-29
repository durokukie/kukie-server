package com.duro.kukie.report.infrastructure

import com.duro.kukie.global.util.logger
import com.duro.kukie.report.application.port.out.ReportOutline
import com.duro.kukie.report.application.port.out.ReportOutlineClient
import com.duro.kukie.report.application.port.out.ReportSource

/** 켜 둔 오픈소스 모델에 먼저 묻고, 꺼져 있거나 답이 없으면 원래 모델(Claude·OpenAI)이 정리한다. */
class FallbackReportOutlineClient(
    private val oss: OssReportOutlineClient,
    private val primary: ReportOutlineClient,
) : ReportOutlineClient {

    private val log = logger()

    override fun outline(source: ReportSource): ReportOutline? {
        if (oss.enabled) {
            val startedAt = System.nanoTime()
            oss.outline(source)?.let {
                log.info("보고서 정리 served_by=oss ms={}", elapsedMs(startedAt))
                return it
            }
            log.info("보고서 정리 oss 실패, 원래 모델로 넘어감 ms={}", elapsedMs(startedAt))
        }
        return primary.outline(source)
    }

    private fun elapsedMs(startedAt: Long) = (System.nanoTime() - startedAt) / 1_000_000
}
