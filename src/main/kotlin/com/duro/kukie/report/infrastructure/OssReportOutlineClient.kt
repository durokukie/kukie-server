package com.duro.kukie.report.infrastructure

import com.duro.kukie.global.config.properties.ReportProperties
import com.duro.kukie.llmmodel.infrastructure.OssChatClient
import com.duro.kukie.report.application.ReportOutlinePrompt
import com.duro.kukie.report.application.port.out.ReportOutline
import com.duro.kukie.report.application.port.out.ReportSource
import tools.jackson.databind.ObjectMapper

/** 오픈소스 모델로 보고서를 정리한다. 꺼져 있거나 답이 없으면 null 이라 원래 모델이 이어 받는다. */
class OssReportOutlineClient(
    private val client: OssChatClient,
    private val reportProperties: ReportProperties,
    private val objectMapper: ObjectMapper,
) {

    val enabled: Boolean
        get() = client.enabled

    fun outline(source: ReportSource): ReportOutline? {
        val text = client.complete(
            OssChatClient.Request(
                system = ReportOutlinePrompt.SYSTEM,
                prompt = ReportOutlinePrompt.of(source),
                schemaName = "report_outline",
                schema = ReportOutlineAnswer.SCHEMA,
                reasoningEffort = reportProperties.outlineEffort,
                maxTokens = MAX_OUTPUT_TOKENS,
            ),
        ) ?: return null
        return runCatching { ReportOutlineAnswer.read(objectMapper.readValue(text, Map::class.java), source) }.getOrNull()
    }

    companion object {
        // 입력과 합쳐 모델 문맥 길이(32K)를 넘으면 vLLM 이 거절한다
        private const val MAX_OUTPUT_TOKENS = 12_000
    }
}
