package com.duro.kukie.cluster.presentation.dto.request

import com.duro.kukie.cluster.application.port.`in`.IssueOkeInstallCodeCommand
import com.duro.kukie.cluster.domain.AccessLevel
import com.duro.kukie.cluster.domain.OkeInstallOptions
import jakarta.validation.constraints.Size
import java.util.UUID

/**
 * OCI Cloud Shell 한 줄에 담을 권한. full 이면 namespaces 를 비우고, limited 면 edit 를 묶을 namespace 를 하나 이상 준다.
 * 기본 namespace 를 비우면 full 은 default, limited 는 첫 namespace 다. 값 확인은 [OkeInstallOptions.problem] 이 한다.
 */
data class IssueOkeInstallCodeRequest(
    val teamId: UUID,
    val accessLevel: AccessLevel,
    val namespaces: List<String>? = null,
    @field:Size(max = 63)
    val defaultNamespace: String? = null,
    @field:Size(max = 100, message = "클러스터 이름은 100자 이하여야 합니다.")
    val name: String? = null,
) {
    fun toCommand(userId: UUID): IssueOkeInstallCodeCommand {
        val chosen = namespaces.orEmpty().map(String::trim).filter(String::isNotEmpty)
        return IssueOkeInstallCodeCommand(
            userId = userId,
            teamId = teamId,
            options = OkeInstallOptions(
                accessLevel = accessLevel,
                namespaces = chosen,
                defaultNamespace = defaultNamespace?.trim()?.ifEmpty { null }
                    ?: if (accessLevel == AccessLevel.LIMITED) chosen.firstOrNull().orEmpty() else DEFAULT_NAMESPACE,
                clusterName = name?.trim()?.ifEmpty { null },
            ),
        )
    }

    private companion object {
        const val DEFAULT_NAMESPACE = "default"
    }
}
