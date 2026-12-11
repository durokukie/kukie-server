package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.OciInstallCodeRepository
import com.duro.kukie.cluster.exception.OciInstallCodeNotFoundException
import com.duro.kukie.global.config.properties.WebAppProperties
import org.springframework.stereotype.Service

/** OCI Cloud Shell 이 받을 Oracle 계정 연결 스크립트. 코드는 쓰지 않는다. */
@Service
class GetOciInstallScriptService(
    private val ociInstallCodeRepository: OciInstallCodeRepository,
    private val ociInstallScript: OciInstallScript,
    private val webAppProperties: WebAppProperties,
) {

    operator fun invoke(code: String): String {
        val ticket = InstallCodes.find(code) { ociInstallCodeRepository.find(it) } ?: throw OciInstallCodeNotFoundException()
        return ociInstallScript.install(OciInstallScript.installUrl(webAppProperties.url, code), ticket.teamId)
    }
}
