package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.DisconnectOciConnectionService
import com.duro.kukie.cluster.application.GetOciConnectionsService
import com.duro.kukie.cluster.application.GetOkeCandidatesService
import com.duro.kukie.cluster.application.IssueOciInstallCodeService
import com.duro.kukie.cluster.application.RegisterOkeClusterService
import com.duro.kukie.cluster.presentation.dto.request.IssueOciInstallCodeRequest
import com.duro.kukie.cluster.presentation.dto.request.RegisterOkeClusterRequest
import com.duro.kukie.cluster.presentation.dto.response.ClusterResponse
import com.duro.kukie.cluster.presentation.dto.response.OciConnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.OciDisconnectionResponse
import com.duro.kukie.cluster.presentation.dto.response.OciInstallCodeResponse
import com.duro.kukie.cluster.presentation.dto.response.OkeClusterCandidateResponse
import com.duro.kukie.global.security.AuthUser
import com.duro.kukie.global.security.Authenticated
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@Authenticated
@RestController
@RequestMapping("/clusters/oci")
class OciClusterController(
    private val issueOciInstallCodeService: IssueOciInstallCodeService,
    private val getOciConnectionsService: GetOciConnectionsService,
    private val disconnectOciConnectionService: DisconnectOciConnectionService,
    private val getOkeCandidatesService: GetOkeCandidatesService,
    private val registerOkeClusterService: RegisterOkeClusterService,
) : OciClusterControllerDocs {

    @PostMapping("/install-code")
    override fun issueOciInstallCode(
        @AuthUser userId: UUID,
        @RequestBody @Valid request: IssueOciInstallCodeRequest,
    ): ResponseEntity<OciInstallCodeResponse> =
        ResponseEntity.ok(issueOciInstallCodeService(request.teamId, userId))

    @GetMapping("/connections")
    override fun getOciConnections(
        @AuthUser userId: UUID,
        @RequestParam teamId: UUID,
    ): ResponseEntity<List<OciConnectionResponse>> =
        ResponseEntity.ok(getOciConnectionsService(teamId, userId))

    @DeleteMapping("/connections/{connectionId}")
    override fun disconnectOciConnection(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
    ): ResponseEntity<OciDisconnectionResponse> =
        ResponseEntity.ok(disconnectOciConnectionService(connectionId, userId))

    @GetMapping("/connections/{connectionId}/candidates")
    override fun getOkeCandidates(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
    ): ResponseEntity<List<OkeClusterCandidateResponse>> =
        ResponseEntity.ok(getOkeCandidatesService(connectionId, userId))

    @PostMapping("/connections/{connectionId}/clusters")
    override fun registerOkeCluster(
        @AuthUser userId: UUID,
        @PathVariable connectionId: UUID,
        @RequestBody @Valid request: RegisterOkeClusterRequest,
    ): ResponseEntity<ClusterResponse> =
        ResponseEntity.status(HttpStatus.CREATED).body(registerOkeClusterService(request.toCommand(userId, connectionId)))
}
