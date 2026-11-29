package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.global.util.logger
import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer
import com.duro.kukie.hosting.application.port.out.HostingFailureAnalyzer.Answer
import com.duro.kukie.hosting.exception.HostingAnalysisFailedException
import org.springframework.stereotype.Component

/** 켜 둔 오픈소스 모델에 먼저 묻고, 꺼져 있거나 답이 없으면 OpenAI 로 넘어간다. */
@Component
class FallbackHostingFailureAnalyzer(
    private val oss: OssHostingFailureAnalyzer,
    private val openAi: OpenAiHostingFailureAnalyzer,
) : HostingFailureAnalyzer {

    private val log = logger()

    override val enabled: Boolean
        get() = oss.enabled || openAi.enabled

    override fun analyze(system: String, prompt: String, answer: Answer): String {
        val clients = listOf<HostingModelClient>(oss, openAi).filter { it.enabled }
        if (clients.isEmpty()) throw HostingAnalysisFailedException()
        clients.forEachIndexed { index, client ->
            val startedAt = System.nanoTime()
            try {
                return client.analyze(system, prompt, answer).also {
                    log.info("배포 실패 분석 served_by={} answer={} ms={}", client.name, answer, (System.nanoTime() - startedAt) / 1_000_000)
                }
            } catch (exception: HostingAnalysisFailedException) {
                if (index == clients.lastIndex) throw exception
                log.info("배포 실패 분석 {} 실패, 다음 모델로 넘어감 ms={}", client.name, (System.nanoTime() - startedAt) / 1_000_000)
            }
        }
        throw HostingAnalysisFailedException()
    }
}
