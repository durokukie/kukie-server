package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer

/** 배포 실패 분석을 맡는 모델 하나. 부르지 못했거나 답이 비었으면 HostingAnalysisFailedException. */
interface HostingModelClient {
    val name: String
    val enabled: Boolean

    fun analyze(system: String, prompt: String, answer: Answer): String
}
