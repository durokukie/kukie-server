package com.duro.kukie.hosting.presentation

import com.duro.kukie.global.security.InternalApi
import com.duro.kukie.hosting.application.GetHostingAnalysisModelService
import com.duro.kukie.hosting.application.ResetHostingAnalysisModelService
import com.duro.kukie.hosting.application.UpdateHostingAnalysisModelService
import com.duro.kukie.hosting.presentation.dto.request.UpdateHostingAnalysisModelRequest
import com.duro.kukie.hosting.presentation.dto.response.HostingAnalysisModelResponse
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@InternalApi
@RestController
@RequestMapping("/internal/hosting/analysis-model")
class InternalHostingAnalysisModelController(
    private val getHostingAnalysisModelService: GetHostingAnalysisModelService,
    private val updateHostingAnalysisModelService: UpdateHostingAnalysisModelService,
    private val resetHostingAnalysisModelService: ResetHostingAnalysisModelService,
) : InternalHostingAnalysisModelControllerDocs {

    @GetMapping
    override fun getHostingAnalysisModel(): ResponseEntity<HostingAnalysisModelResponse> =
        ResponseEntity.ok(getHostingAnalysisModelService())

    @PutMapping
    override fun updateHostingAnalysisModel(
        @RequestBody @Valid request: UpdateHostingAnalysisModelRequest,
    ): ResponseEntity<HostingAnalysisModelResponse> = ResponseEntity.ok(updateHostingAnalysisModelService(request.toCommand()))

    @DeleteMapping
    override fun resetHostingAnalysisModel(): ResponseEntity<HostingAnalysisModelResponse> =
        ResponseEntity.ok(resetHostingAnalysisModelService())
}
