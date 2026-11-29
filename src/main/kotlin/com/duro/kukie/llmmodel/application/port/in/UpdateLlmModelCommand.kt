package com.duro.kukie.llmmodel.application.port.`in`

import com.duro.kukie.llmmodel.application.port.out.LlmModel.Provider

data class UpdateLlmModelCommand(
    val provider: Provider,
    val baseUrl: String?,
    val model: String?,
)
