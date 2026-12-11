package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.ConnectAwsRoleService
import com.duro.kukie.cluster.application.DisconnectAwsConnectionService
import com.duro.kukie.cluster.application.GetAwsAccessTemplateService
import com.duro.kukie.cluster.application.GetAwsConnectionsService
import com.duro.kukie.cluster.application.GetEksCandidatesService
import com.duro.kukie.cluster.application.IssueAwsInstallCodeService
import com.duro.kukie.cluster.application.RegisterEksClusterService
import com.duro.kukie.cluster.application.StartAwsConnectionService
import com.duro.kukie.cluster.presentation.dto.request.AwsTemplateOptionsRequest
import com.duro.kukie.cluster.presentation.dto.request.ConnectAwsRoleRequest
import com.duro.kukie.cluster.presentation.dto.request.GetEksCandidatesRequest
import com.duro.kukie.cluster.presentation.dto.request.IssueAwsInstallCodeRequest
import com.duro.kukie.cluster.presentation.dto.request.RegisterEksClusterRequest
import com.duro.kukie.cluster.presentation.dto.request.StartAwsConnectionRequest
import com.duro.kukie.cluster.presentation.dto.response.AwsConnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.AwsDisconnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.AwsInstallCodeResponse
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import com.duro.kukie.cluster.presentation.dto.response.EksClusterCandidateResponse
import com.duro.kukie.global.security.AuthUser
import com.duro.kukie.global.security.Authenticated
import jakarta.validation.Valid
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@Authenticated
@RestController
@RequestMapping("/clusters/aws")
class AwsClusterController(
    private val startAwsConnectionService: StartAwsConnectionService,
    private val getAwsConnectionsService: GetAwsConnectionsService,
    private val disconnectAwsConnectionService: DisconnectAwsConnectionService,
    private val getEksCandidatesService: GetEksCandidatesService,
    private val registerEksClusterService: RegisterEksClusterService,
    private val connectAwsRoleService: ConnectAwsRoleService,
    private val getAwsAccessTemplateService: GetAwsAccessTemplateService,
    private val issueAwsInstallCodeService: IssueAwsInstallCodeService,
) : AwsClusterControllerDocs {

    @PostMapping("/connections")
    override fun startAwsConnection(
        @AuthUser userId: UUID,
        @RequestBody @Valid request: StartAwsConnectionRequest,
    ): ResponseEntity<AwsConnectionResponse> {
        return ResponseEntity.ok(startAwsConnectionService(request.toCommand(userId)))
    }

    @GetMapping("/connections")
    override fun getAwsConnections(
        @AuthUser userId: UUID,
        @RequestParam teamId: UUID,
    ): ResponseEntity<List<AwsConnectionResponse>> {
        return ResponseEntity.ok(getAwsConnectionsService(teamId, userId))
    }

    @GetMapping("/connections/{connectionId}/template")
    override fun getAwsAccessTemplate(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
        @Valid @ModelAttribute options: AwsTemplateOptionsRequest,
    ): ResponseEntity<String> {
        val file = getAwsAccessTemplateService(connectionId, userId, options.toOptions())
        return ResponseEntity.ok()
            .contentType(YAML)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName).build().toString())
            .body(file.body)
    }

    @PostMapping("/connections/{connectionId}/role")
    override fun connectAwsRole(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
        @RequestBody @Valid request: ConnectAwsRoleRequest,
    ): ResponseEntity<AwsConnectionResponse> {
        return ResponseEntity.ok(connectAwsRoleService(request.toCommand(userId, connectionId)))
    }

    @PostMapping("/connections/{connectionId}/install-code")
    override fun issueAwsInstallCode(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
        @RequestBody @Valid request: IssueAwsInstallCodeRequest,
    ): ResponseEntity<AwsInstallCodeResponse> {
        return ResponseEntity.ok(issueAwsInstallCodeService(request.toCommand(userId, connectionId)))
    }

    @DeleteMapping("/connections/{connectionId}")
    override fun disconnectAwsConnection(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
    ): ResponseEntity<AwsDisconnectionResponse> {
        return ResponseEntity.ok(disconnectAwsConnectionService(connectionId, userId))
    }

    @PostMapping("/candidates")
    override fun getEksCandidates(
        @AuthUser userId: UUID,
        @RequestBody @Valid request: GetEksCandidatesRequest,
    ): ResponseEntity<List<EksClusterCandidateResponse>> {
        return ResponseEntity.ok(getEksCandidatesService(request.toCommand(userId)))
    }

    @PostMapping
    override fun registerEksCluster(
        @AuthUser userId: UUID,
        @RequestBody @Valid request: RegisterEksClusterRequest,
    ): ResponseEntity<ClusterResponse> {
        return ResponseEntity.status(HttpStatus.CREATED).body(registerEksClusterService(request.toCommand(userId)))
    }

    companion object {
        private val YAML = MediaType("application", "yaml", Charsets.UTF_8)
    }
}
