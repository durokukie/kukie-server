package com.duro.kukie.hosting.infrastructure

import com.duro.kukie.global.util.logger
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel
import com.duro.kukie.hosting.application.port.out.HostingAnalysisModelSettings
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper

@Repository
class RedisHostingAnalysisModelSettings(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) : HostingAnalysisModelSettings {

    private val log = logger()

    // Redis 가 잠깐 안 돼도 분석은 환경 변수 설정으로 계속 돈다
    override fun get(): HostingAnalysisModel? = try {
        redisTemplate.opsForValue().get(KEY)?.let { objectMapper.readValue(it, HostingAnalysisModel::class.java) }
    } catch (exception: RuntimeException) {
        log.warn("분석 모델 설정을 읽지 못해 기본값을 씁니다: {}", exception.javaClass.simpleName)
        null
    }

    override fun save(model: HostingAnalysisModel) {
        redisTemplate.opsForValue().set(KEY, objectMapper.writeValueAsString(model))
    }

    override fun clear() {
        redisTemplate.delete(KEY)
    }

    companion object {
        private const val KEY = "hosting:analysis-model"
    }
}
