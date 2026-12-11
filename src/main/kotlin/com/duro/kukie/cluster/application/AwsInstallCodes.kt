package com.duro.kukie.cluster.application

import com.duro.kukie.cluster.domain.AwsInstallCodeRepository
import com.duro.kukie.cluster.domain.AwsInstallTicket
import com.duro.kukie.cluster.exception.AwsInstallCodeNotFoundException

/** AWS CloudShell 한 줄 연결 코드 찾기. 코드 자체는 [InstallCodes] 가 만든다. */
object AwsInstallCodes {

    /** 모양이 틀렸거나, 없거나, 만료된 코드는 모두 AwsInstallCodeNotFoundException 이다. */
    fun AwsInstallCodeRepository.findOrThrow(code: String): AwsInstallTicket =
        InstallCodes.find(code) { find(it) } ?: throw AwsInstallCodeNotFoundException()
}
