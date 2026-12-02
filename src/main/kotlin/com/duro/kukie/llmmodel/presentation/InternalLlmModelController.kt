package com.duro.kukie.llmmodel.presentation

import com.duro.kukie.global.security.InternalApi
import com.duro.kukie.llmmodel.application.GetLlmModelService
import com.duro.kukie.llmmodel.application.ResetLlmModelService
import com.duro.kukie.llmmodel.application.UpdateLlmModelService
import com.duro.kukie.llmmodel.presentation.dto.request.UpdateLlmModelRequest
import com.duro.kukie.llmmodel.presentation.dto.response.LlmModelResponse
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
@RequestMapping("/internal/llm-model")
class InternalLlmModelController(
    private val getLlmModelService: GetLlmModelService,
    private val updateLlmModelService: UpdateLlmModelService,
    private val resetLlmModelService: ResetLlmModelService,
) : InternalLlmModelControllerDocs {

    @GetMapping
    override fun getLlmModel(): ResponseEntity<LlmModelResponse> =
        ResponseEntity.ok(getLlmModelService())

    @PutMapping
    override fun updateLlmModel(
        @RequestBody @Valid request: UpdateLlmModelRequest,
    ): ResponseEntity<LlmModelResponse> = ResponseEntity.ok(updateLlmModelService(request.toCommand()))

    @DeleteMapping
    override fun resetLlmModel(): ResponseEntity<LlmModelResponse> =
        ResponseEntity.ok(resetLlmModelService())
}
