package com.duro.kukie.hosting.application.port.`in`

import com.duro.kukie.hosting.application.port.out.HostingAnalysisModel.Provider

data class UpdateHostingAnalysisModelCommand(
    val provider: Provider,
    val baseUrl: String?,
    val model: String?,
)
