package com.duro.kukie.llmmodel.application.port.out

/** 서버·에이전트를 다시 띄우지 않고 바꾸는 Kukie 전체 LLM 설정. 저장된 값이 없으면 환경 변수(oss-llm.*)를 따른다. */
interface LlmModelSettings {

    /** 저장된 값. 없거나 읽지 못하면 null. */
    fun get(): LlmModel?

    fun save(model: LlmModel)

    fun clear()
}

data class LlmModel(
    val provider: Provider,
    val baseUrl: String? = null,
    val model: String? = null,
) {
    enum class Provider {
        /** 오픈소스 모델에 먼저 묻고, 실패하면 원래 모델(OpenAI·Claude) */
        OSS,

        /** 원래 모델만 */
        OPENAI,
    }
}
