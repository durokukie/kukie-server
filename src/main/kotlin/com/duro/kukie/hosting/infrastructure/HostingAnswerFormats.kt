package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer

/** 모델에 요청하는 답의 JSON 모양. OpenAI 와 오픈소스 모델이 같은 스키마를 쓴다. */
internal object HostingAnswerFormats {

    fun nameOf(answer: Answer): String = if (answer == Answer.START) "start_command" else "failure_analysis"

    fun schemaOf(answer: Answer): Map<String, Any> = if (answer == Answer.START) START else CAUSE

    private val CAUSE = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "cause" to mapOf("type" to "string"),
            "fixes" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
        ),
        "required" to listOf("cause", "fixes"),
        "additionalProperties" to false,
    )

    private val START = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "start" to mapOf("type" to "string"),
            "confident" to mapOf("type" to "boolean"),
            "reason" to mapOf("type" to "string"),
        ),
        "required" to listOf("start", "confident", "reason"),
        "additionalProperties" to false,
    )
}
