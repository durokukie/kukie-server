package com.duro.kukie.llmmodel.infrastructure

import com.duro.kukie.global.util.logger
import com.duro.kukie.llmmodel.application.port.out.LlmModel
import com.duro.kukie.llmmodel.application.port.out.LlmModelSettings
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Repository
import tools.jackson.databind.ObjectMapper

@Repository
class RedisLlmModelSettings(
    private val redisTemplate: StringRedisTemplate,
    private val objectMapper: ObjectMapper,
) : LlmModelSettings {

    private val log = logger()

    // Redis 가 잠깐 안 돼도 환경 변수 설정으로 계속 돈다
    override fun get(): LlmModel? = try {
        redisTemplate.opsForValue().get(KEY)?.let { objectMapper.readValue(it, LlmModel::class.java) }
    } catch (exception: RuntimeException) {
        log.warn("모델 설정을 읽지 못해 기본값을 씁니다: {}", exception.javaClass.simpleName)
        null
    }

    override fun save(model: LlmModel) {
        redisTemplate.opsForValue().set(KEY, objectMapper.writeValueAsString(model))
    }

    override fun clear() {
        redisTemplate.delete(KEY)
    }

    companion object {
        private const val KEY = "llm:model"
    }
}
