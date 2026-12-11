package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.application.OkeInstallCodes.findOrThrow
import com.duro.kukie.cluster.domain.OkeInstallCodeRepository
import com.duro.kukie.global.config.properties.WebAppProperties
import org.springframework.stereotype.Service

/** OCI Cloud Shell 이 받을 연결 스크립트. 코드에 담긴 권한·namespace 와 이 코드의 공개 API 주소를 채운다. 코드는 쓰지 않는다. */
@Service
class GetOkeInstallScriptService(
    private val okeInstallCodeRepository: OkeInstallCodeRepository,
    private val okeInstallScript: OkeInstallScript,
    private val webAppProperties: WebAppProperties,
) {

    operator fun invoke(code: String): String {
        val ticket = okeInstallCodeRepository.findOrThrow(code)
        return okeInstallScript.render(OkeInstallScript.installUrl(webAppProperties.url, code), ticket.options)
    }
}
