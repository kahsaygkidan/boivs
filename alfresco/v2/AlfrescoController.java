package com.dashen.pcafs_backend.alfresco.controller;

import com.dashen.pcafs_backend.alfresco.service.AlfrescoService;
import com.dashen.pcafs_backend.exception.BadRequestAlertException;
import com.dashen.pcafs_backend.paymentRequest.entity.PaymentRequest;
import com.dashen.pcafs_backend.paymentRequest.entity.PaymentRequestDocument;
import com.dashen.pcafs_backend.paymentRequest.repository.PaymentRequestDocumentRepository;
import com.dashen.pcafs_backend.paymentRequest.repository.PaymentRequestRepository;


import com.dashen.pcafs_backend.contract.entity.Contract;
import com.dashen.pcafs_backend.contract.entity.ContractDocument;
import com.dashen.pcafs_backend.contract.repository.ContractDocumentRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/file")
@RequiredArgsConstructor
@Slf4j
public class AlfrescoController {

    private final AlfrescoService alfrescoService;
    private final PaymentRequestDocumentRepository documentRepository;
 
    private final ContractDocumentRepository contractDocumentRepository;
    @GetMapping("/download/{documentId}")
    public void downloadFile(@PathVariable String documentId, HttpServletResponse response)
            throws NoSuchAlgorithmException, KeyManagementException, BadRequestAlertException, IOException {

        log.info("Downloading document with ID: {}", documentId);

        byte[] fileBytes = alfrescoService.downloadFileFromAlfresco(documentId);

        Map<String, String> metadata = alfrescoService.getMetadata(documentId);
        String fileName = metadata.getOrDefault("name", "downloaded_file");
        String mimeType = metadata.getOrDefault("mimeType", MediaType.APPLICATION_OCTET_STREAM_VALUE);

        response.setContentType(mimeType);
        response.setHeader("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
        response.setContentLength(fileBytes.length);

        response.getOutputStream().write(fileBytes);
        response.getOutputStream().flush();
    }
    @DeleteMapping("/{paymentRequestId}/documents/{documentId}")
    public ResponseEntity<Void> deleteDocument(
            @PathVariable Long paymentRequestId,
            @PathVariable String documentId)
            throws NoSuchAlgorithmException, KeyManagementException {

        log.info("Deleting document with ID: {} from payment request: {}", documentId, paymentRequestId);

        // ✅ Find document in database
        PaymentRequestDocument document = documentRepository.findByAlfrescoDocumentId(documentId)
                .orElseThrow(() -> new BadRequestAlertException(
                        "Document not found",
                        "Document",
                        "document.not.found"
                ));

        // ✅ Verify document belongs to payment request
        if (!document.getPaymentRequest().getId().equals(paymentRequestId)) {
            throw new BadRequestAlertException(
                    "Document does not belong to this payment request",
                    "Document",
                    "document.invalid"
            );
        }

        // ✅ Check if payment request is in PENDING status
        if (!document.getPaymentRequest().getStatus().toString().equals("PENDING")) {
            throw new BadRequestAlertException(
                    "Documents can only be deleted from PENDING payment requests",
                    "PaymentRequest",
                    "document.delete.not.allowed"
            );
        }

        try {
            // ✅ Delete from Alfresco
            alfrescoService.deleteFile(documentId);
            log.info("Document deleted from Alfresco: {}", documentId);

            // ✅ Remove from payment request (bi-directional)
            PaymentRequest paymentRequest = document.getPaymentRequest();
            paymentRequest.removeDocument(document);

            // ✅ Delete from database
            documentRepository.delete(document);
            log.info("Document deleted from database: {}", documentId);

            return ResponseEntity.noContent().build();

        } catch (Exception e) {
            log.error("Failed to delete document: {}", e.getMessage());
            throw new BadRequestAlertException(
                    "Failed to delete document: " + e.getMessage(),
                    "Document",
                    "delete.failed"
            );
        }
    }
   // =========================================================
    // DELETE CONTRACT DOCUMENT
    // =========================================================

  
    @DeleteMapping("/contracts/{contractId}/documents/{documentId}")
    public ResponseEntity<Void> deleteContractDocument(
            @PathVariable Long contractId,
            @PathVariable String documentId)
            throws NoSuchAlgorithmException, KeyManagementException {

        log.info("Deleting document with ID: {} from Contract: {}", documentId, contractId);

        // ✅ Find document in database
        ContractDocument document = contractDocumentRepository.findByAlfrescoDocumentId(documentId)
                .orElseThrow(() -> new BadRequestAlertException(
                        "Document not found",
                        "Document",
                        "document.not.found"
                ));

        // ✅ Verify document belongs to Contract
        if (!document.getContract().getId().equals(contractId)) {
            throw new BadRequestAlertException(
                    "Document does not belong to this Contract",
                    "Document",
                    "document.invalid"
            );
        }

        // ✅ Check if payment request is in PENDING status
        if (!document.getContract().getStatus().toString().equals("PENDING")) {
            throw new BadRequestAlertException(
                    "Documents can only be deleted from PENDING payment requests",
                    "Contract",
                    "document.delete.not.allowed"
            );
        }

        try {
            // ✅ Delete from Alfresco
            alfrescoService.deleteFile(documentId);
            log.info("Document deleted from Alfresco: {}", documentId);

            // ✅ Remove from payment request (bi-directional)
            Contract contract = document.getContract();
            contract.removeDocument(document);

            // ✅ Delete from database
            contractDocumentRepository.delete(document);
            log.info("Document deleted from database: {}", documentId);

            return ResponseEntity.noContent().build();

        } catch (Exception e) {
            log.error("Failed to delete document: {}", e.getMessage());
            throw new BadRequestAlertException(
                    "Failed to delete document: " + e.getMessage(),
                    "Document",
                    "delete.failed"
            );
        }
    }

}