package com.duro.kukie.cluster.presentation

import com.duro.kukie.cluster.application.IssueOkeInstallCodeService
import com.duro.kukie.cluster.presentation.dto.request.IssueOkeInstallCodeRequest
import com.duro.kukie.cluster.presentation.dto.response.OkeInstallCodeResponse
import com.duro.kukie.global.security.AuthUser
import com.duro.kukie.global.security.Authenticated
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

@Authenticated
@RestController
@RequestMapping("/clusters/oke")
class OkeClusterController(
    private val issueOkeInstallCodeService: IssueOkeInstallCodeService,
) : OkeClusterControllerDocs {

    @PostMapping("/install-code")
    override fun issueOkeInstallCode(
        @AuthUser userId: UUID,
        @RequestBody @Valid request: IssueOkeInstallCodeRequest,
    ): ResponseEntity<OkeInstallCodeResponse> =
        ResponseEntity.ok(issueOkeInstallCodeService(request.toCommand(userId)))
}
