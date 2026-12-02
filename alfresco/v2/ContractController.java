package com.dashen.pcafs_backend.contract.controller;

import com.dashen.pcafs_backend.contract.dto.ContractRequestDto;
import com.dashen.pcafs_backend.contract.dto.ContractResponseDto;
import com.dashen.pcafs_backend.contract.dto.StartAmendmentRequestDto;
import com.dashen.pcafs_backend.contract.entity.ContractAmendment;

import com.dashen.pcafs_backend.contract.dto.ContractAmendmentRequestDto;
import com.dashen.pcafs_backend.contract.dto.ContractAmendmentResponseDto;
import com.dashen.pcafs_backend.contract.dto.ContractListDto;
import com.dashen.pcafs_backend.contract.service.ContractService;
import com.dashen.pcafs_backend.enums.ContractAmendmentStatus;
import com.dashen.pcafs_backend.exception.BadRequestAlertException;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import lombok.extern.slf4j.Slf4j;

import javax.validation.Valid;
import org.springframework.validation.BindingResult;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
@RequestMapping("/api/v1/contract")
@Slf4j
public class ContractController {

    private final ContractService contractService;

    public ContractController(ContractService contractService) {
        this.contractService = contractService;
    }

    @GetMapping("/findAll")
    public ResponseEntity<Page<ContractListDto>> searchContract(
            @RequestParam(required = false) String query,
            @PageableDefault(size = 10) Pageable pageable) {
        Page<ContractListDto> page = contractService.searchContract(query, pageable);
        return ResponseEntity.ok(page);
    }

    @GetMapping("/findAllByRole")
    public ResponseEntity<Page<ContractListDto>> searchContractByRole(
            @RequestParam(required = false) String query,
            @RequestParam(defaultValue = "false") Boolean isSupervisor,
            @RequestParam(defaultValue = "false") Boolean isMaker,
            @RequestParam(defaultValue = "false") Boolean isChecker,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) String district,
            @PageableDefault(size = 10) Pageable pageable) {

        Page<ContractListDto> page = contractService.searchContractByRole(
                query,
                isSupervisor,
                isMaker,
                isChecker,
                branch,
                district,
                pageable);

        return ResponseEntity.ok(page);
    }

    @GetMapping("/check-duplicate")
    public boolean checkDuplicate(
            @RequestParam Long vendorId,
            @RequestParam String title,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate) {

        return contractService.checkDuplicate(
                vendorId,
                title,
                startDate,
                endDate);
    }

    // @PostMapping("/create", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    // public ResponseEntity<ContractResponseDto> createCustomer( @ModelAttribute
    // @Valid ContractRequestDto requestDto){
    // ContractResponseDto responseDto = contractService.createContract(requestDto);
    // return new ResponseEntity<>(responseDto, HttpStatus.CREATED);
    // }
    @PostMapping(value = "/create", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> createCustomer(
            @Valid @ModelAttribute ContractRequestDto requestDto,
            BindingResult bindingResult) {

        if (bindingResult.hasErrors()) {
            bindingResult.getFieldErrors().forEach(error -> {
                System.out.println(
                        error.getField() + " -> " + error.getDefaultMessage());
            });

            return ResponseEntity.badRequest().body(bindingResult.getAllErrors());
        }

        return ResponseEntity.ok(contractService.createContract(requestDto));
    }
    // @PostMapping(value = "/create", consumes =
    // MediaType.MULTIPART_FORM_DATA_VALUE)
    // public ResponseEntity<ContractResponseDto> createCustomer(
    // @Valid @ModelAttribute ContractRequestDto requestDto) {

    // ContractResponseDto responseDto = contractService.createContract(requestDto);
    // return ResponseEntity.status(HttpStatus.CREATED).body(responseDto);
    // }

    @GetMapping("/getContractById/{id}")
    public ResponseEntity<ContractResponseDto> getContractById(@PathVariable Long id) {
        ContractResponseDto responseDto = contractService.getContractById(id);
        return ResponseEntity.ok(responseDto);
    }

    // @PostMapping("/updateContract/{id}")
    // public ResponseEntity<ContractResponseDto> updateContract(
    // @PathVariable Long id,
    // @RequestBody ContractRequestDto requestDto) {
    // ContractResponseDto responseDto = contractService.updateContract(id,
    // requestDto);
    // return ResponseEntity.ok(responseDto);
    // }
    @PostMapping(value = "/updateContract/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ContractResponseDto> updateContract(
            @PathVariable Long id,
            @ModelAttribute ContractRequestDto requestDto) {

        ContractResponseDto responseDto = contractService.updateContract(id, requestDto);

        return ResponseEntity.ok(responseDto);
    }

    @PostMapping(value = "/amendContract/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ContractResponseDto> amendContract(
            @PathVariable Long id,
            @ModelAttribute ContractRequestDto requestDto) {

        ContractResponseDto responseDto = contractService.amendContract(id, requestDto);

        return ResponseEntity.ok(responseDto);
    }

    // @PostMapping("/amendContract/{id}")
    // public ResponseEntity<ContractResponseDto> amendContract(
    // @PathVariable Long id,
    // @RequestBody ContractRequestDto requestDto) {
    // ContractResponseDto responseDto = contractService.amendContract(id,
    // requestDto);
    // return ResponseEntity.ok(responseDto);
    // }
    @PostMapping("/updateDecision/{id}")
    public ResponseEntity<ContractResponseDto> updateDecision(
            @PathVariable Long id,
            @RequestBody ContractRequestDto requestDto) {
        ContractResponseDto responseDto = contractService.updateDecision(id, requestDto);
        return ResponseEntity.ok(responseDto);
    }

    @PostMapping(value = "/{id}/amendments/start", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> startAmendment(
            @PathVariable Long id,
            @Valid @ModelAttribute ContractAmendmentRequestDto requestDto,
            @AuthenticationPrincipal Jwt jwt) {

        String submittedBy = jwt.getClaimAsString("preferred_username");

        ContractAmendment amendment = contractService.startAmendment(
                id,
                requestDto,
                submittedBy);

        Map<String, Object> response = new HashMap<>();

        response.put("id", amendment.getId());
        response.put("amendmentId", amendment.getId());
        response.put("status", amendment.getAmendmentStatus());

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .contentType(MediaType.APPLICATION_JSON)
                .body(response);
    }

    @GetMapping("/{contractId}/amendments/{amendmentId}")
    public ResponseEntity<ContractAmendmentResponseDto> getAmendmentDetails(
            @PathVariable Long contractId,
            @PathVariable Long amendmentId) {

        ContractAmendmentResponseDto response = contractService.getAmendmentDetails(contractId, amendmentId);

        return ResponseEntity.ok(response);
    }

    // @PostMapping("/{contractId}/amendments/{amendmentId}/approve")
    // public ResponseEntity<ContractAmendment> approveAmendment(
    // @PathVariable Long contractId,
    // @PathVariable Long amendmentId,
    // @AuthenticationPrincipal Jwt jwt) {

    // String decidedBy = jwt.getClaimAsString("preferred_username");

    // ContractAmendment amendment = contractService.approveAmendment(
    // contractId,
    // amendmentId,
    // decidedBy);

    // return ResponseEntity.ok(amendment);
    // }

    @PostMapping("/{contractId}/amendments/{amendmentId}/reject")
    public ResponseEntity<ContractAmendment> rejectAmendment(
            @PathVariable Long contractId,
            @PathVariable Long amendmentId,
            @RequestBody java.util.Map<String, String> request,
            @AuthenticationPrincipal Jwt jwt) {

        String decidedBy = jwt.getClaimAsString("preferred_username");
        String rejectionReason = request.get("rejectionReason");

        ContractAmendment amendment = contractService.rejectAmendment(
                contractId,
                amendmentId,
                decidedBy,
                rejectionReason);

        return ResponseEntity.ok(amendment);
    }

    @PostMapping(value = "/{contractId}/amendments/{amendmentId}/update", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ContractAmendment> updateAmendment(
            @PathVariable Long contractId,
            @PathVariable Long amendmentId,
            @ModelAttribute ContractAmendmentRequestDto requestDto) {

        ContractAmendment amendment = contractService.updateAmendment(
                contractId,
                amendmentId,
                requestDto);

        return ResponseEntity.ok(amendment);
    }

    @PostMapping("/{contractId}/amendments/{amendmentId}/approve")
    public ResponseEntity<ContractAmendment> approveAmendment(
            @PathVariable Long contractId,
            @PathVariable Long amendmentId,
            @AuthenticationPrincipal Jwt jwt) {

        String decidedBy = jwt.getClaimAsString("preferred_username");

        ContractAmendment amendment = contractService.approveAmendment(
                contractId,
                amendmentId,
                decidedBy);

        return ResponseEntity.ok(amendment);
    }

}
