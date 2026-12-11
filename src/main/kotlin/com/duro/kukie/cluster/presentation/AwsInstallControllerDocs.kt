package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.exception.AwsAccountAlreadyConnectedException
import com.duro.kukie.cluster.exception.AwsAccountMismatchException
import com.duro.kukie.cluster.exception.AwsInstallCodeNotFoundException
import com.duro.kukie.cluster.exception.AwsInstallTooManyAttemptsException
import com.duro.kukie.cluster.exception.AwsOidcUnreachableException
import com.duro.kukie.cluster.exception.AwsTemplateNotReadyException
import com.duro.kukie.cluster.presentation.dto.request.CompleteAwsInstallRequest
import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.team.exception.NotTeamAdminException
import com.duro.kukie.team.exception.NotTeamMemberException
import io.swagger.v3.oas.annotations.Operation
import org.springframework.http.ResponseEntity

interface AwsInstallControllerDocs {

    @Operation(
        summary = "CloudShell 한 줄: 템플릿 받기 (공개)",
        description = "로그인 없이 연결 코드로 엽니다. 템플릿 v7 의 발급자 주소·sub·ExternalId 와 코드를 만들 때 고른 " +
            "AccessLevel·AllowedNamespaces·GpuNodeControl·GpuClusterPattern 을 모두 기본값으로 채워 줍니다. 코드를 쓰지는 않습니다. " +
            "오류는 셸이 읽을 한 줄 글(text/plain)입니다.",
    )
    @ApiErrorResponses(AwsInstallCodeNotFoundException::class, AwsTemplateNotReadyException::class)
    fun getAwsInstallTemplate(code: String): ResponseEntity<String>

    @Operation(
        summary = "CloudShell 한 줄: 연결 마치기 (공개)",
        description = "로그인 없이 연결 코드로 엽니다. 받은 계정 번호로 이 연결의 역할 ARN 을 만들어, 코드를 만든 팀 관리자의 " +
            "이름으로 역할 ARN 붙여 넣기와 똑같이 연결합니다(역할을 맡아 보고 저장, EKS access entry 다시 붙이기·레벨 바꾸기). " +
            "성공하면 코드를 지우고 한 줄 글을 줍니다. 방금 만든 역할을 아직 맡을 수 없으면 503(AWS_ROLE_NOT_ASSUMABLE)이라 " +
            "curl --retry 가 다시 부릅니다. 한 코드로 60번까지 시도할 수 있습니다. 오류는 셸이 읽을 한 줄 글(text/plain)입니다.",
    )
    @ApiErrorResponses(
        AwsInstallCodeNotFoundException::class,
        AwsInstallTooManyAttemptsException::class,
        NotTeamMemberException::class,
        NotTeamAdminException::class,
        AwsAccountMismatchException::class,
        AwsAccountAlreadyConnectedException::class,
        AwsOidcUnreachableException::class,
    )
    fun completeAwsInstall(code: String, request: CompleteAwsInstallRequest): ResponseEntity<String>
}
