package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.OkeInstallCodeRepository
import com.duro.kukie.cluster.domain.OkeInstallTicket
import com.duro.kukie.cluster.exception.OkeInstallCodeNotFoundException

/** OCI Cloud Shell 한 줄 연결 코드 찾기. 코드 자체는 [InstallCodes] 가 만든다. */
object OkeInstallCodes {

    /** 모양이 틀렸거나, 없거나, 만료된 코드는 모두 OkeInstallCodeNotFoundException 이다. */
    fun OkeInstallCodeRepository.findOrThrow(code: String): OkeInstallTicket =
        InstallCodes.find(code) { find(it) } ?: throw OkeInstallCodeNotFoundException()
}
