package com.duro.kukie.hosting.application.port.out

/** 서버를 다시 띄우지 않고 바꾸는 분석 모델 설정. 저장된 값이 없으면 환경 변수(oss-llm.*)를 따른다. */
interface HostingAnalysisModelSettings {

    /** 저장된 값. 없거나 읽지 못하면 null. */
    fun get(): HostingAnalysisModel?

    fun save(model: HostingAnalysisModel)

    fun clear()
}

data class HostingAnalysisModel(
    val provider: Provider,
    val baseUrl: String? = null,
    val model: String? = null,
) {
    enum class Provider {
        /** 오픈소스 모델에 먼저 묻고, 실패하면 OpenAI */
        OSS,

        /** OpenAI 만 */
        OPENAI,
    }
}
