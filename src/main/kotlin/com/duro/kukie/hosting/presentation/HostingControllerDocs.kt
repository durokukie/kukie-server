package com.duro.kukie.hosting.presentation

import com.duro.kukie.global.docs.ApiErrorResponses
import com.duro.kukie.hosting.exception.HostingAnalysisDisabledException
import com.duro.kukie.hosting.exception.HostingAnalysisFailedException
import com.duro.kukie.hosting.exception.HostingAnalysisNotAvailableException
import com.duro.kukie.hosting.exception.HostingAppNotFoundException
import com.duro.kukie.hosting.exception.HostingAppSourceMismatchException
import com.duro.kukie.hosting.exception.HostingAppSuspendedException
import com.duro.kukie.hosting.exception.HostingCommandTooSoonException
import com.duro.kukie.hosting.exception.HostingDeploymentNotFoundException
import com.duro.kukie.hosting.exception.HostingDisabledException
import com.duro.kukie.hosting.exception.HostingInvalidLogRangeException
import com.duro.kukie.hosting.exception.HostingLogNotFoundException
import com.duro.kukie.hosting.exception.HostingNotAllowedException
import com.duro.kukie.hosting.exception.HostingRepositoryInUseException
import com.duro.kukie.hosting.exception.HostingRepositoryNotFoundException
import com.duro.kukie.hosting.exception.HostingTooManyAnalysesException
import com.duro.kukie.hosting.exception.HostingUnavailableException
import com.duro.kukie.hosting.exception.HostingUploadMissingException
import com.duro.kukie.hosting.presentation.dto.request.ConnectHostingAppRequest
import com.duro.kukie.hosting.presentation.dto.request.StartHostingAppRequest
import com.duro.kukie.hosting.presentation.dto.response.HostingAppDetailResponse
import com.duro.kukie.hosting.presentation.dto.response.HostingAppRecordResponse
import com.duro.kukie.hosting.presentation.dto.response.HostingAppsResponse
import com.duro.kukie.hosting.presentation.dto.response.HostingCommandResponse
import com.duro.kukie.hosting.presentation.dto.response.HostingFailureAnalysisResponse
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import org.springframework.http.ResponseEntity
import java.time.Instant
import java.util.UUID

interface HostingControllerDocs {

    @Operation(
        summary = "내 호스팅 앱 목록",
        description = "내 계정이 주인인 앱을 줍니다. GitHub 를 연결했으면 그 계정, 아니면 Kukie 계정(githubLogin 이 null)입니다. " +
            "GitHub 계정이 아니면 installation 은 늘 null 이고 레포 배포 없이 업로드로만 배포합니다. " +
            "조직 소유 레포의 앱은 아직 누구에게도 보이지 않습니다. skippedPush 는 배포를 시작하지 못한 마지막 요청이나 push 입니다. " +
            "installation 은 GitHub App 에 읽기를 허용한 레포이고, App 을 설치하지 않았으면 null 입니다. 설치한 뒤 몇 초 지나야 보일 수 있습니다. " +
            "installUrl 은 이 환경의 GitHub App 설치 페이지이고(HOSTING_GITHUB_APP), 허용 레포 바꾸기도 같은 주소입니다.",
    )
    @ApiErrorResponses(HostingUnavailableException::class, HostingDisabledException::class)
    fun getApps(userId: UUID): ResponseEntity<HostingAppsResponse>

    @Operation(
        summary = "레포를 골라 배포 시작",
        description = "installation.repositories 의 레포 하나로 앱을 시작하라고 배포기에 요청합니다. 기본 브랜치의 최신 커밋을 빌드합니다. " +
            "목록에 latest.commandId 가 응답의 commandId 인 앱이 생기면 시작된 것이고, 시작하지 못했으면 skippedPush 로 알려 줍니다. " +
            "그 뒤로는 그 레포의 기본 브랜치에 push 하면 다시 배포됩니다. 고르지 않은 레포의 push 는 배포하지 않습니다. " +
            "배포 시작은 계정마다 1분에 한 번입니다. 더 자주 요청하면 429 입니다.",
    )
    @ApiResponse(responseCode = "202", description = "Accepted")
    @ApiErrorResponses(
        HostingRepositoryNotFoundException::class,
        HostingNotAllowedException::class,
        HostingCommandTooSoonException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun start(userId: UUID, request: StartHostingAppRequest): ResponseEntity<HostingCommandResponse>

    @Operation(
        summary = "호스팅 앱 상세",
        description = "앱과 지금 세대의 배포 이력(최신순 20건)을 줍니다. 배포 기록은 30일 뒤 지워지므로 이력이 비어 있어도 app.latest 로 " +
            "마지막 배포를 보여 줄 수 있습니다. 진행 중인 배포의 updatedAt 이 30분 넘게 지났으면 응답 없음으로 봅니다. " +
            "배포의 build 는 어떻게 빌드됐는지입니다. method 가 auto 면 레포에 Dockerfile 이 없어 배포기가 언어와 시작 명령(build.start)을 " +
            "알아낸 것이고, 틀렸으면 레포의 kukie.json 에 start 를 적어 고칩니다. failure.code 에 not_detected(무슨 앱인지 알아내지 못함), " +
            "no_start(시작 명령을 찾지 못함), start_mismatch(Python 시작 명령의 모듈이 없음, failure.message 에 고칠 kukie.json), " +
            "wrong_root(업로드 맨 위에 앱이 없고 하위 폴더에 있음)가 더해졌습니다. config.manual 이 true 면 레포의 kukie.json 이 자동 배포를 꺼서 " +
            "push 는 배포되지 않고 다시 배포를 요청할 때만 배포됩니다. analysisEnabled 가 true 면 build_failed·build_timeout·start_failed·no_start 로 " +
            "실패한 배포에 AI 원인 분석을 쓸 수 있습니다. runtime 은 앱이 지금 실행 중(running)·띄우는 중(starting)·거듭 죽음(crashing)·잠듦(sleeping)인지와 " +
            "재시작 횟수, 마지막 종료 까닭이고, 배포기가 아직 보지 않았으면 null 입니다.",
    )
    @ApiErrorResponses(HostingAppNotFoundException::class, HostingUnavailableException::class, HostingDisabledException::class)
    fun getApp(userId: UUID, app: String): ResponseEntity<HostingAppDetailResponse>

    @Operation(
        summary = "앱 실행 로그",
        description = "앱이 실행 중에 찍은 로그(stdout·stderr)를 text/plain 으로 줍니다. 배포기가 1분마다 모으므로 방금 찍은 줄은 1~2분 뒤에 보입니다. " +
            "from·to(ISO-8601, 예: 2026-11-20T03:00:00Z)로 기간을 고르고, 없으면 최근 1시간입니다. 기간은 31일까지이고 로그는 30일 보관합니다. " +
            "줄마다 앞에 UTC 시각이 있고, Pod 가 여럿이면 [pod 이름] 이 붙습니다. 10MB 를 넘으면 최근 쪽만 주고 첫 줄에 알립니다. " +
            "잠든 앱은 로그가 없습니다. 로그가 없으면 빈 본문(200)입니다.",
    )
    @ApiErrorResponses(
        HostingAppNotFoundException::class,
        HostingInvalidLogRangeException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun getRuntimeLog(userId: UUID, app: String, from: Instant?, to: Instant?): ResponseEntity<String>

    @Operation(
        summary = "앱 기록 내려받기",
        description = "앱 정보, 지금 실행 상태, 남아 있는 배포 기록 전부(30일)를 JSON 파일 하나로 줍니다(Content-Disposition: attachment). " +
            "서비스가 끝나면 기록을 돌려주지 않으므로 사용자가 받아 두는 용도입니다.",
    )
    @ApiErrorResponses(HostingAppNotFoundException::class, HostingUnavailableException::class, HostingDisabledException::class)
    fun exportRecord(userId: UUID, app: String): ResponseEntity<HostingAppRecordResponse>

    @Operation(
        summary = "빌드 로그",
        description = "배포의 빌드 로그 전체를 text/plain 으로 줍니다. 빌드가 끝난 뒤에만 있습니다(배포의 hasLog). 5MB 를 넘으면 뒤쪽만 있습니다.",
    )
    @ApiErrorResponses(
        HostingAppNotFoundException::class,
        HostingLogNotFoundException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun getBuildLog(userId: UUID, app: String, deploymentId: String): ResponseEntity<String>

    @Operation(
        summary = "실패 원인 AI 분석",
        description = "build_failed·build_timeout·start_failed·no_start 로 실패한 배포의 로그 끝(12KB)과 빌드 정보를 AI(llm-model 설정에 따라 오픈소스 모델, 안 되면 OpenAI)에 보내 " +
            "원인과 고칠 방법을 추정합니다. 소스 코드는 보내지 않고, 키·토큰처럼 보이는 값은 가려서 보냅니다. 답은 틀릴 수 있으니 AI 추정으로 보여 주세요. " +
            "계정마다 하루 10번이고, 같은 배포를 다시 물으면 저장해 둔 답을 주며(cached) 횟수를 쓰지 않습니다. 몇 초에서 수십 초 걸립니다.",
    )
    @ApiErrorResponses(
        HostingAppNotFoundException::class,
        HostingDeploymentNotFoundException::class,
        HostingAnalysisNotAvailableException::class,
        HostingTooManyAnalysesException::class,
        HostingAnalysisFailedException::class,
        HostingAnalysisDisabledException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun analyzeFailure(userId: UUID, app: String, deploymentId: String): ResponseEntity<HostingFailureAnalysisResponse>

    @Operation(
        summary = "업로드 앱에 레포 연결",
        description = "코딩 에이전트가 올린 폴더로 만든 앱(uploaded 가 true)에 installation.repositories 의 레포 하나를 잇습니다. " +
            "그 레포의 기본 브랜치 최신 커밋을 앱 이름과 주소 그대로 곧바로 배포하고, 그 뒤로는 그 레포에 push 할 때마다 배포됩니다. " +
            "레포 내용이 지금 떠 있는 업로드와 달라도 막지 않습니다. 새 커밋이 빌드되거나 뜨지 않아도 연결은 남고, 업로드 버전이 계속 돕니다. " +
            "앱의 latest.commandId 가 응답의 commandId 가 되면 시작된 것이고, 거절되면 skippedPush 의 commandId 로 알려 줍니다. " +
            "레포 하나에는 앱 하나만 연결할 수 있습니다. 연결을 끊거나 업로드 앱으로 되돌릴 수는 없습니다.",
    )
    @ApiResponse(responseCode = "202", description = "Accepted")
    @ApiErrorResponses(
        HostingAppNotFoundException::class,
        HostingAppSourceMismatchException::class,
        HostingRepositoryNotFoundException::class,
        HostingRepositoryInUseException::class,
        HostingAppSuspendedException::class,
        HostingNotAllowedException::class,
        HostingCommandTooSoonException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun connect(userId: UUID, app: String, request: ConnectHostingAppRequest): ResponseEntity<HostingCommandResponse>

    @Operation(
        summary = "다시 배포",
        description = "기본 브랜치의 최신 커밋을 다시 배포하라고 배포기에 요청합니다. 업로드로 만든 앱은 마지막 배포에 쓴 업로드를 다시 " +
            "보내고, 그 업로드가 하루 보관이 지나 지워졌으면 409 HOSTING_UPLOAD_MISSING 입니다(에이전트로 다시 올림). 바로 시작되지 않을 수 있습니다. 앱의 latest.commandId 가 " +
            "응답의 commandId 가 되면 시작된 것입니다. 같은 앱에 1분 안에 다시 요청하면 429 입니다.",
    )
    @ApiResponse(responseCode = "202", description = "Accepted")
    @ApiErrorResponses(
        HostingAppNotFoundException::class,
        HostingAppSourceMismatchException::class,
        HostingAppSuspendedException::class,
        HostingUploadMissingException::class,
        HostingCommandTooSoonException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun redeploy(userId: UUID, app: String): ResponseEntity<HostingCommandResponse>

    @Operation(
        summary = "호스팅 앱 삭제",
        description = "앱과 이미지를 지우라고 배포기에 요청합니다. 목록에서 앱이 없어지면 끝난 것입니다. 그 전에 같은 레포에 push 한 배포는 " +
            "함께 지워질 수 있습니다.",
    )
    @ApiResponse(responseCode = "202", description = "Accepted")
    @ApiErrorResponses(
        HostingAppNotFoundException::class,
        HostingAppSuspendedException::class,
        HostingCommandTooSoonException::class,
        HostingUnavailableException::class,
        HostingDisabledException::class,
    )
    fun delete(userId: UUID, app: String): ResponseEntity<HostingCommandResponse>
}
