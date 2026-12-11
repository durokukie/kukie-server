package com.duro.kukie.cluster.application.port.`in`

import com.duro.kukie.cluster.domain.OciConnectionSettings

/** secret 이 toString 으로 로그에 새지 않게 data class 로 두지 않는다. */
class CompleteOciInstallCommand(
    val code: String,
    val tenancyId: String,
    val settings: OciConnectionSettings,
    val clientSecret: String,
)
