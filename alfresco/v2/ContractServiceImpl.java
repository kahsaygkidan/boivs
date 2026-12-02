package com.dashen.pcafs_backend.contract.service;

import com.dashen.pcafs_backend.alfresco.service.AlfrescoService;
import com.dashen.pcafs_backend.contract.entity.AmendmentDocument;
import com.dashen.pcafs_backend.contract.entity.AmendmentMilestone;
import com.dashen.pcafs_backend.contract.entity.Contract;
import com.dashen.pcafs_backend.contract.entity.ContractAmendment;
import com.dashen.pcafs_backend.contract.entity.ContractHistory;
import com.dashen.pcafs_backend.contract.entity.PaymentSchedule;
import com.dashen.pcafs_backend.milestone.entity.MilestoneHistory;
import com.dashen.pcafs_backend.contract.repository.ContractRepository;
import com.dashen.pcafs_backend.contract.repository.ContractHistoryRepository;
import com.dashen.pcafs_backend.contract.repository.PaymentScheduleRepository;
import com.dashen.pcafs_backend.paymentRequest.repository.PaymentRequestRepository;

import com.dashen.pcafs_backend.contract.entity.PaymentScheduleHistory;
import com.dashen.pcafs_backend.enums.ScheduleStatus;

import com.dashen.pcafs_backend.exception.BadRequestAlertException;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;

import com.dashen.pcafs_backend.vendor.entity.Vendor;

import com.dashen.pcafs_backend.milestone.entity.Milestone;
import com.dashen.pcafs_backend.project.repository.ProjectRepository;
import com.dashen.pcafs_backend.budget.repository.BudgetRepository;
import com.dashen.pcafs_backend.vendor.repository.VendorRepository;
import com.dashen.pcafs_backend.milestone.repository.MilestoneRepository;
import com.dashen.pcafs_backend.milestone.dto.MilestoneRequestDto;
import com.dashen.pcafs_backend.milestone.repository.MilestoneHistoryRepository;
import com.dashen.pcafs_backend.contract.repository.PaymentScheduleHistoryRepository;
import com.dashen.pcafs_backend.paymentRequest.repository.PaymentRequestAllocationRepository;

import com.dashen.pcafs_backend.contract.entity.ContractDocument;
import com.dashen.pcafs_backend.contract.entity.ContractHistoryDocument;
import com.dashen.pcafs_backend.contract.repository.AmendmentDocumentRepository;
import com.dashen.pcafs_backend.contract.repository.ContractAmendmentRepository;
import com.dashen.pcafs_backend.contract.repository.ContractDocumentRepository;
import com.dashen.pcafs_backend.contract.dto.*;

import com.dashen.pcafs_backend.common.service.AuditorAwareImpl;
import java.time.LocalDate;
import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;
import org.springframework.format.annotation.DateTimeFormat;

import com.dashen.pcafs_backend.enums.ContractAmendmentStatus;
import com.dashen.pcafs_backend.enums.ContractStatus;
import com.dashen.pcafs_backend.enums.MilestoneCalculationType;
import com.dashen.pcafs_backend.enums.PaymentStatus;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.web.multipart.MultipartFile;
import java.time.LocalDateTime;
import java.util.stream.Collectors;
import java.util.*;
import java.util.function.Function;
import java.lang.Integer;

@Service
@Slf4j
@Transactional
@RequiredArgsConstructor
public class ContractServiceImpl implements ContractService {

        private final ContractRepository contractRepository;
        private final ModelMapper mapper;

        private final ProjectRepository projectRepository;
        private final BudgetRepository budgetRepository;
        private final VendorRepository vendorRepository;
        private final PaymentScheduleRepository paymentScheduleRepository;
        private final MilestoneRepository milestoneRepository;
        private final ContractHistoryRepository contractHistoryRepository;
        private final AuditorAwareImpl auditorAware;
        private final PaymentRequestRepository paymentRequestRepository;

        private final MilestoneHistoryRepository milestoneHistoryRepository;
        private final PaymentScheduleHistoryRepository paymentScheduleHistoryRepository;
        private final ContractDocumentRepository documentRepository;
        private final AlfrescoService alfrescoService;
        private final PaymentRequestAllocationRepository paymentRequestAllocationRepository;
        private final ContractAmendmentRepository contractAmendmentRepository;
        private final AmendmentDocumentRepository amendmentDocumentRepository;

        private String generateContractNumber() {

                int year = LocalDate.now().getYear();

                Integer maxSequence = contractRepository.findMaxContractSequenceByYear(
                                String.valueOf(year));

                int nextSequence = (maxSequence == null ? 0 : maxSequence) + 1;

                return String.format(
                                "CN/%04d/%d",
                                nextSequence,
                                year);
        }

        @Override
        @Transactional(readOnly = true)
        public Page<ContractListDto> searchContractByRole(
                        String query,
                        Boolean isSupervisor,
                        Boolean isMaker,
                        Boolean isChecker,
                        String branch,
                        String district,
                        Pageable pageable) {

                String processedSearchTerm = StringUtils.hasText(query)
                                ? query.trim()
                                : null;

                Page<ContractListDto> contracts = contractRepository.searchContractByRole(
                                processedSearchTerm,
                                isSupervisor,
                                isMaker,
                                isChecker,
                                branch,
                                district,
                                pageable);

                // Extract contract IDs
                List<Long> contractIds = contracts.getContent()
                                .stream()
                                .map(ContractListDto::getId)
                                .filter(Objects::nonNull)
                                .toList();

                if (contractIds.isEmpty()) {
                        return contracts;
                }

                // Retrieve pending amendments
                List<ContractAmendment> pendingAmendments = contractAmendmentRepository
                                .findByContract_IdInAndAmendmentStatus(
                                                contractIds,
                                                ContractAmendmentStatus.PENDING);

                // Map pending amendments by contract ID
                Map<Long, ContractAmendment> amendmentMap = pendingAmendments.stream()
                                .filter(amendment -> amendment.getContract() != null)
                                .collect(Collectors.toMap(
                                                amendment -> amendment.getContract().getId(),
                                                amendment -> amendment,
                                                (existing, replacement) -> existing));

                // Attach pending amendment summary
                contracts.getContent().forEach(contract -> {

                        ContractAmendment amendment = amendmentMap.get(contract.getId());

                        if (amendment != null) {
                                contract.setPendingAmendment(
                                                ContractAmendmentResponseDto.builder()
                                                                .id(amendment.getId())
                                                                .versionNumber(amendment.getVersionNumber())
                                                                .amendmentStatus(amendment.getAmendmentStatus())
                                                                .amendmentReason(amendment.getAmendmentReason())
                                                                .submittedBy(amendment.getSubmittedBy())
                                                                .submittedDate(amendment.getSubmittedDate())
                                                                .build());
                        }
                });

                return contracts;
        }

        @Override
        @Transactional(readOnly = true)
        public Page<ContractListDto> searchContract(String query, Pageable pageable) {

                // 1. Normalize search term
                String processedSearchTerm = StringUtils.hasText(query)
                                ? query.trim()
                                : null;

                // 2. Retrieve contracts
                Page<ContractListDto> contracts = contractRepository.searchContract(
                                processedSearchTerm,
                                pageable);

                // 3. Extract contract IDs
                List<Long> contractIds = contracts.getContent()
                                .stream()
                                .map(ContractListDto::getId)
                                .filter(Objects::nonNull)
                                .toList();

                if (contractIds.isEmpty()) {
                        return contracts;
                }

                // 4. Retrieve pending amendments for these contracts
                List<ContractAmendment> pendingAmendments = contractAmendmentRepository
                                .findByContract_IdInAndAmendmentStatus(
                                                contractIds,
                                                ContractAmendmentStatus.PENDING);

                // 5. Map pending amendments by contract ID
                Map<Long, ContractAmendment> amendmentMap = pendingAmendments.stream()
                                .filter(amendment -> amendment.getContract() != null)
                                .collect(Collectors.toMap(
                                                amendment -> amendment.getContract().getId(),
                                                amendment -> amendment,
                                                (existing, replacement) -> existing));

                // 6. Attach pending amendment summary to contract results
                contracts.getContent().forEach(contract -> {

                        ContractAmendment amendment = amendmentMap.get(contract.getId());

                        if (amendment != null) {

                                contract.setPendingAmendment(
                                                ContractAmendmentResponseDto.builder()
                                                                .id(amendment.getId())
                                                                .versionNumber(amendment.getVersionNumber())
                                                                .amendmentStatus(amendment.getAmendmentStatus())
                                                                .amendmentReason(amendment.getAmendmentReason())
                                                                .submittedBy(amendment.getSubmittedBy())
                                                                .submittedDate(amendment.getSubmittedDate())
                                                                .build());
                        }
                });

                return contracts;
        }

        @Transactional
        @Override
        public ContractResponseDto createContract(ContractRequestDto requestDto) {
                List<ContractDocument> documents = new ArrayList<>();
                validateDuplicateContract(requestDto);

                Vendor vendor = getVendor(requestDto.getVendorId());

                Contract contract = buildContract(requestDto, vendor);

                Contract saved = contractRepository.save(contract);
                // 7. ✅ Upload and attach documents to the payment request
                List<ContractDocument> attachedDocuments = uploadAndAttachDocuments(
                                requestDto.getDocuments(),
                                requestDto.getDocumentDescriptions(),
                                saved);

                createMilestones(saved, requestDto);

                createPaymentSchedules(saved, requestDto);

                return mapper.map(saved, ContractResponseDto.class);
        }

        // ✅ New method to handle document uploads
        private List<ContractDocument> uploadAndAttachDocuments(
                        List<MultipartFile> files,
                        List<String> descriptions,
                        Contract contract) {

                List<ContractDocument> attachedDocuments = new ArrayList<>();

                // If no files, return empty list
                if (files == null || files.isEmpty()) {
                        log.debug("No documents to attach to contract: {}", contract.getId());
                        return attachedDocuments;
                }

                // Ensure descriptions list is not null
                List<String> docDescriptions = descriptions != null ? descriptions : new ArrayList<>();

                for (int i = 0; i < files.size(); i++) {

                        MultipartFile file = files.get(i);

                        try {

                                // Skip empty files
                                if (file.isEmpty()) {
                                        log.warn("Skipping empty file at index {}", i);
                                        continue;
                                }

                                // Upload to Alfresco
                                String alfrescoDocumentId = alfrescoService.uploadFileToAlfresco(file);

                                log.debug(
                                                "Uploaded document to Alfresco with ID: {}",
                                                alfrescoDocumentId);

                                // Get description for this document
                                String description = (i < docDescriptions.size()
                                                && docDescriptions.get(i) != null)
                                                                ? docDescriptions.get(i)
                                                                : file.getOriginalFilename();

                                // Create document entity
                                ContractDocument document = ContractDocument.builder()
                                                .alfrescoDocumentId(alfrescoDocumentId)
                                                .fileName(file.getOriginalFilename())
                                                .fileSize(file.getSize())
                                                .contentType(file.getContentType())
                                                .uploadedAt(LocalDateTime.now())
                                                .description(description)
                                                .contract(contract)
                                                .build();

                                // Save to database
                                ContractDocument savedDocument = documentRepository.save(document);

                                attachedDocuments.add(savedDocument);

                                // Add to contract
                                contract.addDocument(savedDocument);

                                log.debug(
                                                "Document attached successfully. Document ID: {}, Alfresco ID: {}",
                                                savedDocument.getId(),
                                                alfrescoDocumentId);

                        } catch (BadRequestAlertException e) {

                                // Keep the actual Alfresco reason in the backend log
                                log.warn(
                                                "Document upload rejected for file '{}': {}",
                                                file.getOriginalFilename(),
                                                e.getMessage());

                                // Send a clean business message to frontend
                                throw new BadRequestAlertException(
                                                "The file '" + file.getOriginalFilename()
                                                                + "' already exists. Please choose a different file.",
                                                "Document",
                                                "document.already.exists");

                        } catch (Exception e) {

                                // Keep technical details in backend logs
                                log.error(
                                                "Unexpected error while uploading document '{}'",
                                                file.getOriginalFilename(),
                                                e);

                                // Send clean message to frontend
                                throw new BadRequestAlertException(
                                                "Unable to upload the file '"
                                                                + file.getOriginalFilename()
                                                                + "'. Please try again.",
                                                "Document",
                                                "document.upload.failed");
                        }
                }

                log.info(
                                "Successfully attached {} documents to contract: {}",
                                attachedDocuments.size(),
                                contract.getId());

                return attachedDocuments;
        }

        private Vendor getVendor(Long vendorId) {
                return vendorRepository.findById(vendorId)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Vendor not found",
                                                "Contract",
                                                "vendorNotFound"));
        }

        private void validateDuplicateContract(ContractRequestDto requestDto) {

                if (contractRepository.existsByVendorIdAndTitleIgnoreCaseAndStartDate(
                                requestDto.getVendorId(),
                                requestDto.getTitle(),
                                requestDto.getStartDate(),
                                requestDto.getEndDate())) {

                        throw new BadRequestAlertException(
                                        "A contract with the same vendor, title, and date range already exists",
                                        "Contract",
                                        "duplicateContract");
                }
        }

        private Contract buildContract(ContractRequestDto requestDto, Vendor vendor) {

                return Contract.builder()
                                .contractNumber(generateContractNumber())
                                .title(requestDto.getTitle())
                                .description(requestDto.getDescription())
                                .type(requestDto.getType())
                                .startDate(requestDto.getStartDate())
                                .endDate(requestDto.getEndDate())
                                .contractValue(requestDto.getContractValue())
                                .totalPaidAmount(BigDecimal.ZERO)
                                .currency(requestDto.getCurrency())
                                .paymentTerms(requestDto.getPaymentTerms())
                                .requesterDepartment(requestDto.getRequesterDepartment())
                                .requesterWorkUnit(requestDto.getRequesterWorkUnit())
                                .status(ContractStatus.PENDING)
                                .paymentStatus(PaymentStatus.UN_PAID)
                                .remainingAmount(requestDto.getContractValue())
                                .vendor(vendor)
                                .build();
        }

        // milestone based contracrt with diff parameter
        private void createMilestones(Contract contract, ContractRequestDto requestDto) {
                if ("MilestoneBased".equalsIgnoreCase(requestDto.getPaymentTerms())
                                && requestDto.getMilestones() != null) {

                        for (MilestoneRequestDto milestoneDto : requestDto.getMilestones()) {

                                Milestone milestone = Milestone.builder()
                                                .orderNo(milestoneDto.getOrderNo())
                                                .name(milestoneDto.getName())
                                                .description(milestoneDto.getDescription())
                                                .dueDate(milestoneDto.getDueDate())
                                                .amount(milestoneDto.getAmount())
                                                // ✅ Map new fields
                                                .calculationType(milestoneDto.getCalculationType() != null
                                                                ? milestoneDto.getCalculationType()
                                                                : MilestoneCalculationType.FIXED_AMOUNT)
                                                .quantity(milestoneDto.getQuantity())
                                                .unitRate(milestoneDto.getUnitRate())
                                                .percentage(milestoneDto.getPercentage())
                                                // Defaults
                                                .paidAmount(BigDecimal.ZERO)
                                                .status(ScheduleStatus.PLANNED)
                                                .paymentStatus(PaymentStatus.UN_PAID)
                                                .paymentHasRequested(false)
                                                .contract(contract)
                                                .build();

                                // ✅ Calculate the final amount based on the parameter
                                milestone.calculateAmount(contract.getContractValue());

                                milestoneRepository.save(milestone);
                        }
                }
        }

        private void createPaymentSchedules(Contract contract,
                        ContractRequestDto requestDto) {

                switch (requestDto.getPaymentTerms().toUpperCase()) {

                        case "YEARLY":
                                createYearlySchedules(contract, requestDto);
                                break;

                        case "MONTHLY":
                                createMonthlySchedules(contract, requestDto);
                                break;

                        case "QUARTERLY":
                                createQuarterlySchedules(contract, requestDto);
                                break;

                        default:
                                break;
                }
        }

        private void createMonthlySchedules(
                        Contract contract,
                        ContractRequestDto requestDto) {

                List<PaymentSchedule> schedules = new ArrayList<>();

                LocalDate start = requestDto.getStartDate();
                LocalDate end = requestDto.getEndDate();

                if (start == null || end == null || !start.isBefore(end)) {
                        throw new BadRequestAlertException(
                                        "Contract end date must be after start date",
                                        "Contract",
                                        "invalid_contract_dates");
                }

                // Count monthly periods whose start dates fall before the contract end.
                int numberOfPeriods = 0;

                while (start.plusMonths(numberOfPeriods).isBefore(end)) {
                        numberOfPeriods++;
                }

                BigDecimal contractValue = requestDto.getContractValue();

                BigDecimal monthlyAmount = contractValue.divide(
                                BigDecimal.valueOf(numberOfPeriods),
                                contractValue.scale(),
                                RoundingMode.HALF_UP);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < numberOfPeriods; i++) {

                        LocalDate periodStart = start.plusMonths(i);
                        LocalDate nextPeriodStart = start.plusMonths(i + 1);

                        // Avoid overlapping periods and include the contract end date
                        // in the final schedule.
                        LocalDate periodEnd = nextPeriodStart.isBefore(end)
                                        ? nextPeriodStart.minusDays(1)
                                        : end;

                        // Put any rounding difference into the final schedule.
                        BigDecimal amount = (i == numberOfPeriods - 1)
                                        ? contractValue.subtract(allocatedAmount)
                                        : monthlyAmount;

                        PaymentSchedule paymentSchedule = PaymentSchedule.builder()
                                        .contract(contract)
                                        .year(periodStart.getYear())
                                        .frequency("MONTHLY")
                                        .periodNumber(i + 1)
                                        .periodName("MONTH_" + (i + 1))
                                        .periodStartDate(periodStart)
                                        .periodEndDate(periodEnd)
                                        .scheduledAmount(amount)
                                        .remainingAmount(amount)
                                        .paidAmount(BigDecimal.ZERO)
                                        .status(ScheduleStatus.PLANNED)
                                        .paymentStatus(PaymentStatus.UN_PAID)
                                        .paymentHasRequested(false)
                                        .build();

                        schedules.add(paymentSchedule);
                        allocatedAmount = allocatedAmount.add(amount);
                }

                paymentScheduleRepository.saveAll(schedules);

                log.info(
                                "Created {} monthly payment schedules for contract {}",
                                schedules.size(),
                                contract.getId());
        }

        private void createQuarterlySchedules(
                        Contract contract,
                        ContractRequestDto requestDto) {

                createPeriodicSchedules(
                                contract,
                                requestDto.getStartDate(),
                                requestDto.getEndDate(),
                                requestDto.getContractValue(),
                                3,
                                "QUARTERLY",
                                "Q",
                                1);
        }

        private void createYearlySchedules(
                        Contract contract,
                        ContractRequestDto requestDto) {

                createPeriodicSchedules(
                                contract,
                                requestDto.getStartDate(),
                                requestDto.getEndDate(),
                                requestDto.getContractValue(),
                                12,
                                "YEARLY",
                                "YEAR_",
                                1);
        }

        private void createAmendPeriodicSchedules(
                        Contract contract,
                        LocalDate startDate,
                        LocalDate endDate,
                        BigDecimal totalAmount,
                        int intervalMonths,
                        String frequency,
                        String periodPrefix,
                        int firstPeriodNumber) {

                if (startDate == null || endDate == null
                                || !startDate.isBefore(endDate)) {
                        throw new BadRequestAlertException(
                                        "Contract end date must be after start date",
                                        "Contract",
                                        "invalid_contract_dates");
                }

                if (totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new BadRequestAlertException(
                                        "Contract value must be greater than zero",
                                        "Contract",
                                        "invalid_contract_value");
                }

                List<PaymentSchedule> schedules = new ArrayList<>();

                // Count periods whose start dates are strictly before the end date.
                int numberOfPeriods = 0;

                while (startDate.plusMonths((long) numberOfPeriods * intervalMonths)
                                .isBefore(endDate)) {
                        numberOfPeriods++;
                }

                BigDecimal periodAmount = totalAmount.divide(
                                BigDecimal.valueOf(numberOfPeriods),
                                2,
                                RoundingMode.HALF_UP);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < numberOfPeriods; i++) {

                        LocalDate periodStart = startDate.plusMonths(
                                        (long) i * intervalMonths);

                        LocalDate nextPeriodStart = startDate.plusMonths(
                                        (long) (i + 1) * intervalMonths);

                        LocalDate periodEnd = nextPeriodStart.isBefore(endDate)
                                        ? nextPeriodStart.minusDays(1)
                                        : endDate;

                        int periodNumber = firstPeriodNumber + i;

                        // The last schedule receives any rounding difference.
                        BigDecimal amount = (i == numberOfPeriods - 1)
                                        ? totalAmount.subtract(allocatedAmount)
                                        : periodAmount;

                        PaymentSchedule schedule = PaymentSchedule.builder()
                                        .contract(contract)
                                        .year(periodStart.getYear())
                                        .frequency(frequency)
                                        .periodNumber(periodNumber)
                                        .periodName(periodPrefix + periodNumber)
                                        .periodStartDate(periodStart)
                                        .periodEndDate(periodEnd)
                                        .scheduledAmount(amount)
                                        .remainingAmount(amount)
                                        .paidAmount(BigDecimal.ZERO)
                                        .status(ScheduleStatus.APPROVED)
                                        .paymentStatus(PaymentStatus.UN_PAID)
                                        .paymentHasRequested(false)
                                        .build();

                        schedules.add(schedule);
                        allocatedAmount = allocatedAmount.add(amount);
                }

                paymentScheduleRepository.saveAll(schedules);

                log.info(
                                "Created {} {} payment schedules for contract {}",
                                schedules.size(),
                                frequency,
                                contract.getId());
        }

        private void createPeriodicSchedules(
                        Contract contract,
                        LocalDate startDate,
                        LocalDate endDate,
                        BigDecimal totalAmount,
                        int intervalMonths,
                        String frequency,
                        String periodPrefix,
                        int firstPeriodNumber) {

                if (startDate == null || endDate == null
                                || !startDate.isBefore(endDate)) {
                        throw new BadRequestAlertException(
                                        "Contract end date must be after start date",
                                        "Contract",
                                        "invalid_contract_dates");
                }

                if (totalAmount == null || totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new BadRequestAlertException(
                                        "Contract value must be greater than zero",
                                        "Contract",
                                        "invalid_contract_value");
                }

                List<PaymentSchedule> schedules = new ArrayList<>();

                // Count periods whose start dates are strictly before the end date.
                int numberOfPeriods = 0;

                while (startDate.plusMonths((long) numberOfPeriods * intervalMonths)
                                .isBefore(endDate)) {
                        numberOfPeriods++;
                }

                BigDecimal periodAmount = totalAmount.divide(
                                BigDecimal.valueOf(numberOfPeriods),
                                2,
                                RoundingMode.HALF_UP);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < numberOfPeriods; i++) {

                        LocalDate periodStart = startDate.plusMonths(
                                        (long) i * intervalMonths);

                        LocalDate nextPeriodStart = startDate.plusMonths(
                                        (long) (i + 1) * intervalMonths);

                        LocalDate periodEnd = nextPeriodStart.isBefore(endDate)
                                        ? nextPeriodStart.minusDays(1)
                                        : endDate;

                        int periodNumber = firstPeriodNumber + i;

                        // The last schedule receives any rounding difference.
                        BigDecimal amount = (i == numberOfPeriods - 1)
                                        ? totalAmount.subtract(allocatedAmount)
                                        : periodAmount;

                        PaymentSchedule schedule = PaymentSchedule.builder()
                                        .contract(contract)
                                        .year(periodStart.getYear())
                                        .frequency(frequency)
                                        .periodNumber(periodNumber)
                                        .periodName(periodPrefix + periodNumber)
                                        .periodStartDate(periodStart)
                                        .periodEndDate(periodEnd)
                                        .scheduledAmount(amount)
                                        .remainingAmount(amount)
                                        .paidAmount(BigDecimal.ZERO)
                                        .status(ScheduleStatus.PLANNED)
                                        .paymentStatus(PaymentStatus.UN_PAID)
                                        .paymentHasRequested(false)
                                        .build();

                        schedules.add(schedule);
                        allocatedAmount = allocatedAmount.add(amount);
                }

                paymentScheduleRepository.saveAll(schedules);

                log.info(
                                "Created {} {} payment schedules for contract {}",
                                schedules.size(),
                                frequency,
                                contract.getId());
        }

        @Override
        public ContractResponseDto getContractById(Long id) {
                Contract existingContract = contractRepository.findById(id)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Contract with ID " + id + " not found.",
                                                "Contract",
                                                "Contract_not_found"));

                List<ContractDocument> documents = documentRepository.findByContractId(id);

                ContractResponseDto responseDto = mapper.map(existingContract, ContractResponseDto.class);

                responseDto.setDocuments(
                                documents.stream()
                                                .map(doc -> mapper.map(doc, ContractDocumentDto.class))
                                                .collect(Collectors.toList()));
                // Get requested milestones from PaymentRequestAllocation
                List<Long> requestedMilestoneIds = paymentRequestAllocationRepository
                                .findRequestedMilestoneIdsByContractId(id);

                // Get requested payment schedules from PaymentRequestAllocation
                List<Long> requestedScheduleIds = paymentRequestAllocationRepository
                                .findRequestedScheduleIdsByContractId(id);
                boolean hasRequestedSchedule = paymentRequestAllocationRepository
                                .existsRequestedScheduleByContractId(
                                                id);
                responseDto.setRequestedMilestoneIds(requestedMilestoneIds);
                responseDto.setRequestedScheduleIds(requestedScheduleIds);

                boolean contractInfoLocked = !requestedMilestoneIds.isEmpty()
                                || !requestedScheduleIds.isEmpty();
                responseDto.setContractInfoLocked(contractInfoLocked);
                return responseDto;

        }

        @Override
        @Transactional
        public ContractResponseDto amendContract(
                        Long id,
                        ContractRequestDto requestDto) {

                log.info("Amending contract. Contract ID: {}", id);

                // =========================================================
                // 1. Find existing contract
                // =========================================================

                Contract contract = contractRepository.findById(id)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Contract not found",
                                                "Contract",
                                                "not_found"));

                // =========================================================
                // 2. Only APPROVED contracts can be amended
                // =========================================================

                if (contract.getStatus() != ContractStatus.APPROVED) {
                        throw new BadRequestAlertException(
                                        "Only APPROVED contracts can be amended",
                                        "Contract",
                                        "not_allowed");
                }
                String oldPaymentTerms = contract.getPaymentTerms();

                BigDecimal oldContractValue = contract.getContractValue();

                LocalDate oldStartDate = contract.getStartDate();
                LocalDate oldEndDate = contract.getEndDate();
                Integer nextVersion = contractHistoryRepository
                                .findMaxVersionByContractId(id)
                                .orElse(0) + 1;

                LocalDate amendmentDate = LocalDate.now();
                // =========================================================
                // Payment Term Change Rule
                // Payment terms can ONLY be changed when there are
                // NO locked/requested payment schedules.
                // =========================================================

                boolean termChanged = !Objects.equals(
                                oldPaymentTerms,
                                requestDto.getPaymentTerms());

                if (termChanged) {

                        boolean hasLockedSchedules = paymentRequestAllocationRepository
                                        .existsRequestedScheduleByContractId(id);

                        if (hasLockedSchedules) {

                                throw new BadRequestAlertException(
                                                "Payment terms cannot be changed because one or more payment schedules have already been requested.",
                                                "Contract",
                                                "payment_terms_locked");
                        }

                        log.info(
                                        "Payment terms changed for contract {}. No locked schedules found. {} -> {}",
                                        id,
                                        oldPaymentTerms,
                                        requestDto.getPaymentTerms());
                }
                List<Long> lockedMilestoneIds = paymentRequestAllocationRepository
                                .findRequestedMilestoneIdsByContractId(id);

                Set<Long> lockedMilestoneIdSet = new HashSet<>(lockedMilestoneIds);

                List<Milestone> existingMilestones = milestoneRepository.findEntityByContractId(id);
                boolean milestoneChange = "MilestoneBased".equalsIgnoreCase(oldPaymentTerms)
                                &&
                                hasMilestoneChanges(
                                                existingMilestones,
                                                requestDto.getMilestones(),
                                                lockedMilestoneIdSet);
                List<Milestone> unlockedMilestones = existingMilestones.stream()
                                .filter(milestone -> !lockedMilestoneIdSet.contains(milestone.getId()))
                                .collect(Collectors.toList());
                // allschedule
                List<PaymentSchedule> allSchedules = paymentScheduleRepository.findByContractId(id);
                Set<Long> lockedScheduleIds = new HashSet<>(
                                paymentRequestAllocationRepository
                                                .findRequestedScheduleIdsByContractId(id));
                List<PaymentSchedule> unlockedSchedules = allSchedules.stream()
                                .filter(schedule -> !lockedScheduleIds.contains(schedule.getId()))
                                .collect(Collectors.toList());
                // =========================================================
                // 3. IMPORTANT:
                // Capture OLD values before changing the contract
                // =========================================================

                // =========================================================
                // 4. Detect financial changes
                // =========================================================

                boolean valueChanged = oldContractValue == null
                                ? requestDto.getContractValue() != null
                                : requestDto.getContractValue() == null
                                                || oldContractValue.compareTo(
                                                                requestDto.getContractValue()) != 0;

                boolean dateChanged = !Objects.equals(
                                oldStartDate,
                                requestDto.getStartDate())
                                ||
                                !Objects.equals(
                                                oldEndDate,
                                                requestDto.getEndDate());

                boolean financialChange = valueChanged
                                || dateChanged
                                || termChanged;

                log.info(
                                "Contract amendment. financialChange={}, valueChanged={}, " +
                                                "dateChanged={}, termChanged={}, oldPaymentTerms={}, newPaymentTerms={}",
                                financialChange,
                                valueChanged,
                                dateChanged,
                                termChanged,
                                oldPaymentTerms,
                                requestDto.getPaymentTerms());

                // =========================================================
                // 5. ALWAYS create ContractHistory
                //
                // This captures the OLD contract before modification.
                // =========================================================

                ContractHistory contractHistory = ContractHistory.from(
                                contract,
                                nextVersion,
                                amendmentDate);

                contractHistoryRepository.save(contractHistory);

                contractHistoryRepository.flush();

                // Old documents are now preserved in history
                documentRepository.deleteByContractId(id);
                documentRepository.flush();

                // =========================================================
                // 6. ONLY financial changes create financial history
                //
                // IMPORTANT:
                // We use OLD payment terms here because history represents
                // the data that existed BEFORE the amendment.
                // =========================================================

                if (financialChange || milestoneChange) {

                        // -----------------------------------------------------
                        // OLD contract was MilestoneBased
                        // -----------------------------------------------------

                        if ("MilestoneBased".equalsIgnoreCase(oldPaymentTerms)) {

                                if (!unlockedMilestones.isEmpty()) {

                                        // milestoneHistoryRepository.saveAll(
                                        // MilestoneHistory.from(unlockedMilestones)
                                        // );
                                        MilestoneHistory.from(
                                                        unlockedMilestones,
                                                        nextVersion,
                                                        amendmentDate);

                                        log.info(
                                                        "Saved {} UNLOCKED milestone history records for contract {}",
                                                        unlockedMilestones.size(),
                                                        id);
                                }

                        }

                        // -----------------------------------------------------
                        // OLD contract was Schedule Based
                        // -----------------------------------------------------

                        else {

                                if (!unlockedSchedules.isEmpty()) {
                                        paymentScheduleHistoryRepository.saveAll(
                                                        PaymentScheduleHistory.from(
                                                                        unlockedSchedules,
                                                                        nextVersion,
                                                                        amendmentDate));
                                        // paymentScheduleHistoryRepository.saveAll(
                                        // PaymentScheduleHistory.from(unlockedSchedules)
                                        // );

                                        log.info(
                                                        "Saved {} UNLOCKED payment schedule history records for contract {}",
                                                        unlockedSchedules.size(),
                                                        id);
                                }
                        }
                }

                // =========================================================
                // 7. Update the CURRENT contract
                // =========================================================

                contract.setTitle(requestDto.getTitle());
                contract.setType(requestDto.getType());
                contract.setDescription(requestDto.getDescription());
                contract.setContractValue(requestDto.getContractValue());
                contract.setStatus(ContractStatus.PENDING);
                contract.setStartDate(requestDto.getStartDate());
                contract.setEndDate(requestDto.getEndDate());

                contract.setPaymentTerms(requestDto.getPaymentTerms());

                // Optional fields if they are amendable
                contract.setCurrency(requestDto.getCurrency());

                // contract.setRequesterDepartment(
                // requestDto.getRequesterDepartment()
                // );

                // contract.setRequesterWorkUnit(
                // requestDto.getRequesterWorkUnit()
                // );

                // Vendor
                if (requestDto.getVendorId() != null) {

                        Vendor vendor = getVendor(requestDto.getVendorId());

                        contract.setVendor(vendor);
                }

                // Recalculate remaining amount only according to your
                // business rule. For an amendment, this may need to account
                // for already paid amounts.
                if (requestDto.getContractValue() != null) {

                        BigDecimal totalPaid = contract.getTotalPaidAmount() != null
                                        ? contract.getTotalPaidAmount()
                                        : BigDecimal.ZERO;

                        contract.setRemainingAmount(
                                        requestDto.getContractValue()
                                                        .subtract(totalPaid));
                }

                Contract savedContract = contractRepository.save(contract);

                // =========================================================
                // 8. Upload NEW documents if provided
                //
                // Old documents are already preserved in
                // ContractHistoryDocument.
                //
                // New documents belong to the CURRENT contract.
                // =========================================================

                if (requestDto.getDocuments() != null
                                && !requestDto.getDocuments().isEmpty()) {

                        uploadAndAttachDocuments(
                                        requestDto.getDocuments(),
                                        requestDto.getDocumentDescriptions(),
                                        savedContract);
                }

                // =========================================================
                // 9. NON-FINANCIAL AMENDMENT
                //
                // No milestone/schedule recalculation.
                // =========================================================

                if (!financialChange && !milestoneChange) {

                        log.info(
                                        "Non-financial amendment completed for contract {}",
                                        id);

                        return mapper.map(
                                        savedContract,
                                        ContractResponseDto.class);
                }

                // =========================================================
                // 10. FINANCIAL AMENDMENT
                //
                // IMPORTANT:
                // We now use NEW payment terms to determine what the
                // CURRENT contract should contain.
                // =========================================================

                // =========================================================
                // NEW CONTRACT IS MILESTONE BASED
                // =========================================================

                if ("MilestoneBased".equalsIgnoreCase(
                                savedContract.getPaymentTerms())) {

                        amendMilestoneContract(
                                        savedContract,
                                        requestDto);
                }

                // =========================================================
                // NEW CONTRACT IS SCHEDULE BASED
                // =========================================================

                else {

                        boolean hasLockedSchedules = paymentRequestAllocationRepository
                                        .existsRequestedScheduleByContractId(
                                                        id);
                        // ||
                        // paymentScheduleRepository
                        // .existsByContractIdAndPaidAmountGreaterThanZero(id);

                        log.info(
                                        "Contract {} has locked schedules: {}",
                                        id,
                                        hasLockedSchedules);

                        if (!hasLockedSchedules) {

                                // No locked schedules:
                                // remove old schedules and generate completely new ones.

                                paymentScheduleRepository.deleteByContractId(id);

                                createPaymentSchedules(
                                                savedContract,
                                                requestDto);

                        } else {

                                // Some/all schedules are locked.
                                // Preserve locked schedules and redistribute/create
                                // unlocked/remaining schedules.

                                handleLockedAwareRecalculation(
                                                savedContract);
                        }

                        paymentScheduleRepository.flush();
                }

                // =========================================================
                // 11. Return updated contract
                // =========================================================

                return mapper.map(
                                savedContract,
                                ContractResponseDto.class);
        }

        private boolean hasMilestoneChanges(
                        List<Milestone> existingMilestones,
                        List<MilestoneRequestDto> requestedMilestones,
                        Set<Long> lockedMilestoneIds) {

                if (requestedMilestones == null) {
                        return false;
                }

                Map<Long, Milestone> existingById = existingMilestones.stream()
                                .collect(Collectors.toMap(
                                                Milestone::getId,
                                                milestone -> milestone));

                // Check existing/new milestones
                for (MilestoneRequestDto dto : requestedMilestones) {

                        // New milestone
                        if (dto.getId() == null) {
                                return true;
                        }

                        Milestone existing = existingById.get(dto.getId());

                        if (existing == null) {
                                return true;
                        }

                        // Locked milestones are NOT amendable
                        if (lockedMilestoneIds.contains(existing.getId())) {
                                continue;
                        }

                        if (!Objects.equals(
                                        existing.getOrderNo(),
                                        dto.getOrderNo())) {
                                return true;
                        }

                        if (!Objects.equals(
                                        existing.getName(),
                                        dto.getName())) {
                                return true;
                        }

                        if (!Objects.equals(
                                        existing.getDescription(),
                                        dto.getDescription())) {
                                return true;
                        }

                        if (!Objects.equals(
                                        existing.getDueDate(),
                                        dto.getDueDate())) {
                                return true;
                        }

                        if (existing.getAmount() == null
                                        ? dto.getAmount() != null
                                        : dto.getAmount() == null
                                                        || existing.getAmount().compareTo(dto.getAmount()) != 0) {
                                return true;
                        }
                }

                // Existing unlocked milestone removed from request
                Set<Long> requestedIds = requestedMilestones.stream()
                                .map(MilestoneRequestDto::getId)
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet());

                boolean unlockedMilestoneRemoved = existingMilestones.stream()
                                .filter(m -> !lockedMilestoneIds.contains(m.getId()))
                                .anyMatch(m -> !requestedIds.contains(m.getId()));

                return unlockedMilestoneRemoved;
        }

        private ContractHistory createContractHistoryWithDocuments(
                        Contract contract,
                        Integer versionNumber,
                        LocalDate amendmentDate) {

                Integer nextVersion = contractHistoryRepository
                                .findMaxVersionByContractId(contract.getId())
                                .orElse(0) + 1;

                amendmentDate = LocalDate.now();
                // =========================================================
                // 1. Create history from OLD contract
                // =========================================================

                ContractHistory history = ContractHistory.from(
                                contract,
                                nextVersion,
                                amendmentDate);

                // =========================================================
                // 2. Get documents belonging to OLD contract
                // =========================================================

                List<ContractDocument> existingDocuments = documentRepository.findByContractId(
                                contract.getId());

                // =========================================================
                // 3. Copy documents into ContractHistoryDocument
                // =========================================================

                if (existingDocuments != null
                                && !existingDocuments.isEmpty()) {

                        for (ContractDocument document : existingDocuments) {

                                ContractHistoryDocument historyDocument = mapper.map(document,
                                                ContractHistoryDocument.class);

                                historyDocument.setId(null);
                                historyDocument.setContractHistory(history);

                                history.addDocument(historyDocument);

                                // history.addDocument(historyDocument);
                                // // Make sure this document belongs to the history
                                // historyDocument.setContractHistory(history);

                                // history.addDocument(historyDocument);
                        }
                }

                log.info(
                                "Created contract history for contract {} with {} document(s)",
                                contract.getId(),
                                existingDocuments != null
                                                ? existingDocuments.size()
                                                : 0);

                return history;
        }

        private void amendScheduleContract(
                        Contract contract,
                        ContractRequestDto requestDto) {

                Integer nextVersion = contractHistoryRepository
                                .findMaxVersionByContractId(contract.getId())
                                .orElse(0) + 1;

                LocalDate amendmentDate = LocalDate.now();

                paymentScheduleHistoryRepository.saveAll(
                                PaymentScheduleHistory.from(
                                                paymentScheduleRepository.findByContractId(
                                                                contract.getId()),
                                                nextVersion,
                                                amendmentDate));

                boolean hasLockedSchedules =
                                // paymentRequestAllocationRepository.existsByContract_IdAndPaymentHasRequestedTrue(contract.getId());
                                paymentRequestAllocationRepository
                                                .existsRequestedScheduleByContractId(contract.getId());

                if (!hasLockedSchedules) {

                        paymentScheduleRepository.deleteByContractId(contract.getId());

                        createPaymentSchedules(contract, requestDto);

                } else {

                        handleLockedAwareRecalculation(contract);

                }
        }

        @Override
        @Transactional
        public ContractAmendment startAmendment(
                        Long contractId,
                        ContractAmendmentRequestDto requestDto,
                        String submittedBy) {

                if (requestDto == null) {
                        throw new BadRequestAlertException(
                                        "Amendment request is required.",
                                        "Contract",
                                        "amendment_request_required");
                }

                if (!StringUtils.hasText(requestDto.getAmendmentReason())) {
                        throw new BadRequestAlertException(
                                        "Amendment reason is required.",
                                        "Contract",
                                        "amendment_reason_required");
                }

                if (!StringUtils.hasText(submittedBy)) {
                        throw new BadRequestAlertException(
                                        "Submitted by is required.",
                                        "Contract",
                                        "submitted_by_required");
                }

                Contract contract = contractRepository.findById(contractId)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Contract not found with ID: " + contractId,
                                                "Contract",
                                                "contract_not_found"));

                if (contract.getStatus() != ContractStatus.APPROVED) {
                        throw new BadRequestAlertException(
                                        "Only approved contracts can be amended.",
                                        "Contract",
                                        "contract_not_approved");
                }

                boolean pendingExists = contractAmendmentRepository
                                .existsByContract_IdAndAmendmentStatus(
                                                contractId,
                                                ContractAmendmentStatus.PENDING);

                if (pendingExists) {
                        throw new BadRequestAlertException(
                                        "This contract already has a pending amendment.",
                                        "Contract",
                                        "pending_amendment_exists");
                }

                Integer nextVersion = contractAmendmentRepository
                                .findTopByContract_IdOrderByVersionNumberDesc(contractId)
                                .map(a -> a.getVersionNumber() + 1)
                                .orElse(1);

                Vendor proposedVendor = contract.getVendor();

                if (requestDto.getProposedVendorId() != null) {
                        proposedVendor = vendorRepository.findById(
                                        requestDto.getProposedVendorId())
                                        .orElseThrow(() -> new BadRequestAlertException(
                                                        "Vendor not found with ID: "
                                                                        + requestDto.getProposedVendorId(),
                                                        "Vendor",
                                                        "vendor_not_found"));
                }

                ContractAmendment amendment = ContractAmendment.builder()
                                .contract(contract)
                                .proposedTitle(requestDto.getProposedTitle())
                                .proposedDescription(requestDto.getProposedDescription())
                                .proposedType(requestDto.getProposedType())
                                .proposedStartDate(requestDto.getProposedStartDate())
                                .proposedEndDate(requestDto.getProposedEndDate())
                                .proposedContractValue(requestDto.getProposedContractValue())
                                .proposedCurrency(requestDto.getProposedCurrency())
                                .proposedPaymentTerms(requestDto.getProposedPaymentTerms())
                                .proposedRequesterWorkUnit(
                                                requestDto.getProposedRequesterWorkUnit())
                                .proposedRequesterDepartment(
                                                requestDto.getProposedRequesterDepartment())
                                .proposedVendor(proposedVendor)
                                .versionNumber(nextVersion)
                                .amendmentReason(requestDto.getAmendmentReason().trim())
                                .submittedBy(submittedBy.trim())
                                .submittedDate(LocalDateTime.now())
                                .amendmentStatus(ContractAmendmentStatus.PENDING)
                                .build();

                // Store proposed milestones only for milestone-based payment terms.
                if ("MilestoneBased".equalsIgnoreCase(
                                requestDto.getProposedPaymentTerms())) {

                        if (requestDto.getProposedMilestones() == null
                                        || requestDto.getProposedMilestones().isEmpty()) {
                                throw new BadRequestAlertException(
                                                "At least one milestone is required for milestone-based payment terms.",
                                                "ContractAmendment",
                                                "milestones_required");
                        }

                        for (AmendmentMilestoneRequestDto dto : requestDto.getProposedMilestones()) {

                                if (dto == null) {
                                        continue;
                                }

                                if (!StringUtils.hasText(dto.getName())) {
                                        throw new BadRequestAlertException(
                                                        "Milestone name is required.",
                                                        "ContractAmendment",
                                                        "milestone_name_required");
                                }

                                MilestoneCalculationType calculationType = dto.getCalculationType() != null
                                                ? dto.getCalculationType()
                                                : MilestoneCalculationType.FIXED_AMOUNT;

                                if (calculationType != MilestoneCalculationType.ADVANCE_PAYMENT
                                                && dto.getDueDate() == null) {

                                        throw new BadRequestAlertException(
                                                        "Milestone due date is required unless calculation type is ADVANCE_PAYMENT.",
                                                        "ContractAmendment",
                                                        "milestone_due_date_required");
                                }

                                if (dto.getAmount() == null
                                                || dto.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                                        throw new BadRequestAlertException(
                                                        "Milestone amount must be greater than zero.",
                                                        "ContractAmendment",
                                                        "invalid_milestone_amount");
                                }

                                AmendmentMilestone proposed = AmendmentMilestone.builder()
                                                .originalMilestoneId(dto.getOriginalMilestoneId())
                                                .name(dto.getName().trim())
                                                .description(dto.getDescription())
                                                .dueDate(dto.getDueDate())
                                                .amount(dto.getAmount())
                                                .orderNo(dto.getOrderNo())
                                                .calculationType(calculationType)
                                                .quantity(dto.getQuantity())
                                                .unitRate(dto.getUnitRate())
                                                .percentage(dto.getPercentage())
                                                .build();

                                amendment.addProposedMilestone(proposed);
                        }
                }
                // Save amendment and proposed milestones.
                ContractAmendment savedAmendment = contractAmendmentRepository.save(amendment);

                // Upload supporting documents.
                if (requestDto.getDocuments() != null
                                && !requestDto.getDocuments().isEmpty()) {

                        uploadAndAttachAmendmentDocuments(
                                        requestDto.getDocuments(),
                                        requestDto.getDocumentDescriptions(),
                                        savedAmendment);
                }

                return contractAmendmentRepository.save(savedAmendment);
        }

        private void amendMilestoneContract(
                        Contract contract,
                        ContractRequestDto requestDto) {

                List<Milestone> existingMilestones = milestoneRepository.findEntityByContractId(
                                contract.getId());

                List<Long> lockedMilestoneIds = paymentRequestAllocationRepository
                                .findRequestedMilestoneIdsByContractId(
                                                contract.getId());

                boolean hasLockedMilestones = !lockedMilestoneIds.isEmpty();

                log.info(
                                "Contract {} - locked milestone IDs: {}",
                                contract.getId(),
                                lockedMilestoneIds);

                // =====================================================
                // NO LOCKED MILESTONES
                // =====================================================

                if (!hasLockedMilestones) {

                        milestoneRepository.deleteByContractId(
                                        contract.getId());

                        createMilestones(
                                        contract,
                                        requestDto);

                        return;
                }

                // =====================================================
                // SOME MILESTONES ARE LOCKED
                // =====================================================

                updateLockedAwareMilestones(
                                contract,
                                requestDto,
                                existingMilestones,
                                new HashSet<>(lockedMilestoneIds));
        }

        @Override
        @Transactional(readOnly = true)
        public ContractAmendmentResponseDto getAmendmentDetails(
                        Long contractId,
                        Long amendmentId) {

                ContractAmendment amendment = contractAmendmentRepository
                                .findByIdAndContract_Id(amendmentId, contractId)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Amendment not found for this contract.",
                                                "ContractAmendment",
                                                "amendment_not_found"));

                return ContractAmendmentResponseDto.builder()

                                // Basic information
                                .id(amendment.getId())
                                .contractId(contractId)

                                // Proposed contract terms
                                .proposedTitle(amendment.getProposedTitle())
                                .proposedDescription(amendment.getProposedDescription())
                                .proposedType(amendment.getProposedType())
                                .proposedStartDate(amendment.getProposedStartDate())
                                .proposedEndDate(amendment.getProposedEndDate())
                                .proposedContractValue(amendment.getProposedContractValue())
                                .proposedCurrency(amendment.getProposedCurrency())
                                .proposedPaymentTerms(amendment.getProposedPaymentTerms())
                                .proposedRequesterWorkUnit(
                                                amendment.getProposedRequesterWorkUnit())
                                .proposedRequesterDepartment(
                                                amendment.getProposedRequesterDepartment())

                                // Vendor information
                                .proposedVendorId(
                                                amendment.getProposedVendor() != null
                                                                ? amendment.getProposedVendor().getId()
                                                                : null)
                                .proposedVendorName(
                                                amendment.getProposedVendor() != null
                                                                ? amendment.getProposedVendor().getName()
                                                                : null)

                                // Amendment information
                                .versionNumber(amendment.getVersionNumber())
                                .amendmentReason(amendment.getAmendmentReason())
                                .submittedBy(amendment.getSubmittedBy())
                                .submittedDate(amendment.getSubmittedDate())
                                .amendmentStatus(amendment.getAmendmentStatus())

                                // Checker information
                                .decidedBy(amendment.getDecidedBy())
                                .decisionDate(amendment.getDecisionDate())
                                .rejectionReason(amendment.getRejectionReason())

                                // Attached documents
                                .documents(
                                                amendment.getDocuments() == null
                                                                ? List.of()
                                                                : amendment.getDocuments().stream()
                                                                                .map(document -> AmendmentDocumentDTO
                                                                                                .builder()
                                                                                                .id(document.getId())
                                                                                                .alfrescoDocumentId(
                                                                                                                document.getAlfrescoDocumentId())
                                                                                                .fileName(document
                                                                                                                .getFileName())
                                                                                                .fileSize(document
                                                                                                                .getFileSize())
                                                                                                .contentType(document
                                                                                                                .getContentType())
                                                                                                .uploadedAt(document
                                                                                                                .getUploadedAt())
                                                                                                .description(document
                                                                                                                .getDescription())
                                                                                                .build())
                                                                                .toList())

                                .build();
        }

        private void updateLockedAwareMilestones(
                        Contract contract,
                        ContractRequestDto requestDto,
                        List<Milestone> existingMilestones,
                        Set<Long> lockedMilestoneIds) {
                // =====================================================
                // 1. Calculate locked amount
                // =====================================================

                BigDecimal lockedAmount = existingMilestones.stream()
                                .filter(m -> lockedMilestoneIds.contains(m.getId()))
                                .map(Milestone::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                // =====================================================
                // 2. Calculate remaining contract amount
                // =====================================================

                BigDecimal remainingAmount = contract.getContractValue()
                                .subtract(lockedAmount);

                if (remainingAmount.compareTo(BigDecimal.ZERO) < 0) {

                        throw new BadRequestAlertException(
                                        "Locked milestones exceed the amended contract value",
                                        "Contract",
                                        "invalid_milestone_amount");
                }

                // =====================================================
                // 3. Update existing UNLOCKED milestones
                // =====================================================

                BigDecimal requestedUnlockedAmount = BigDecimal.ZERO;

                for (MilestoneRequestDto dto : requestDto.getMilestones()) {

                        if (dto.getId() == null) {
                                continue;
                        }

                        Milestone milestone = milestoneRepository.findById(dto.getId())
                                        .orElseThrow(() -> new BadRequestAlertException(
                                                        "Milestone not found",
                                                        "Milestone",
                                                        "milestone_not_found"));

                        // Locked milestone cannot be changed
                        if (lockedMilestoneIds.contains(milestone.getId())) {
                                continue;
                        }

                        milestone.setOrderNo(dto.getOrderNo());
                        milestone.setName(dto.getName());
                        milestone.setDescription(dto.getDescription());
                        milestone.setDueDate(dto.getDueDate());
                        milestone.setAmount(dto.getAmount());
                        milestone.setRemainingAmount(dto.getAmount());

                        milestone.setStatus(ScheduleStatus.APPROVED);
                        milestone.setPaymentStatus(PaymentStatus.UN_PAID);
                        milestone.setPaymentHasRequested(false);
                        milestoneRepository.save(milestone);

                        requestedUnlockedAmount = requestedUnlockedAmount.add(dto.getAmount());
                }

                // =====================================================
                // 4. Calculate amount available for NEW milestones
                // =====================================================

                BigDecimal existingUnlockedAmount = existingMilestones.stream()
                                .filter(m -> !lockedMilestoneIds.contains(m.getId()))
                                .map(Milestone::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                /*
                 * The request contains the new definition of unlocked
                 * milestones.
                 *
                 * We need to determine whether there is an amount left
                 * for newly-added milestones.
                 */

                BigDecimal newMilestoneAmount = remainingAmount.subtract(requestedUnlockedAmount);

                if (newMilestoneAmount.compareTo(BigDecimal.ZERO) < 0) {

                        throw new BadRequestAlertException(
                                        "Milestone amounts exceed the amended contract value",
                                        "Contract",
                                        "invalid_milestone_amount");
                }

                // =====================================================
                // 5. Create NEW milestones if required
                // =====================================================

                createNewMilestones(
                                contract,
                                requestDto,
                                newMilestoneAmount,
                                existingMilestones);
        }

        private void createNewMilestones(
                        Contract contract,
                        ContractRequestDto requestDto,
                        BigDecimal availableAmount,
                        List<Milestone> existingMilestones) {

                if (availableAmount.compareTo(BigDecimal.ZERO) <= 0) {
                        return;
                }

                List<MilestoneRequestDto> newMilestones = requestDto.getMilestones()
                                .stream()
                                .filter(dto -> dto.getId() == null)
                                .collect(Collectors.toList());

                if (newMilestones.isEmpty()) {

                        throw new BadRequestAlertException(
                                        "Remaining contract amount requires a new milestone",
                                        "Contract",
                                        "missing_new_milestone");
                }

                BigDecimal requestedNewAmount = newMilestones.stream()
                                .map(MilestoneRequestDto::getAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                if (requestedNewAmount.compareTo(availableAmount) != 0) {

                        throw new BadRequestAlertException(
                                        "New milestone amounts must equal the remaining contract amount",
                                        "Contract",
                                        "invalid_new_milestone_amount");
                }

                for (MilestoneRequestDto dto : newMilestones) {

                        Milestone milestone = Milestone.builder()
                                        .orderNo(dto.getOrderNo())
                                        .name(dto.getName())
                                        .description(dto.getDescription())
                                        .dueDate(dto.getDueDate())
                                        .amount(dto.getAmount())
                                        .paidAmount(BigDecimal.ZERO)
                                        .remainingAmount(dto.getAmount())
                                        .status(ScheduleStatus.APPROVED)
                                        .paymentStatus(PaymentStatus.UN_PAID)
                                        .paymentHasRequested(false)
                                        .contract(contract)
                                        .build();

                        milestoneRepository.save(milestone);
                }
        }

        private void handleLockedAwareRecalculation(Contract contract) {

                // List<PaymentSchedule> lockedSchedules =
                // paymentScheduleRepository.findLockedByContractId(contract.getId());

                // List<PaymentSchedule> unlockedSchedules =
                // paymentScheduleRepository.findUnlockedByContractId(contract.getId());
                List<PaymentSchedule> allSchedules = paymentScheduleRepository.findByContractId(
                                contract.getId());

                Set<Long> lockedScheduleIds = new HashSet<>(
                                paymentRequestAllocationRepository
                                                .findRequestedScheduleIdsByContractId(
                                                                contract.getId()));

                List<PaymentSchedule> lockedSchedules = allSchedules.stream()
                                .filter(schedule -> lockedScheduleIds.contains(schedule.getId()))
                                .collect(Collectors.toList());

                List<PaymentSchedule> unlockedSchedules = allSchedules.stream()
                                .filter(schedule -> !lockedScheduleIds.contains(schedule.getId()))
                                .collect(Collectors.toList());
                // =====================================================
                // 1. Calculate amount already locked
                // =====================================================

                BigDecimal lockedAmount = lockedSchedules.stream()
                                .map(PaymentSchedule::getScheduledAmount)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                BigDecimal remainingAmount = contract.getContractValue().subtract(lockedAmount);

                if (remainingAmount.compareTo(BigDecimal.ZERO) < 0) {
                        throw new BadRequestAlertException(
                                        "Locked schedules exceed the amended contract value",
                                        "Contract",
                                        "invalid_recalculation");
                }

                // =====================================================
                // 2. If there are unlocked schedules,
                // redistribute remaining amount among them
                // =====================================================

                if (!unlockedSchedules.isEmpty()) {

                        redistributeUnlockedSchedules(
                                        unlockedSchedules,
                                        remainingAmount);

                        return;
                }

                // =====================================================
                // 3. ALL schedules are locked
                // =====================================================

                if (remainingAmount.compareTo(BigDecimal.ZERO) == 0) {
                        return;
                }

                // Last existing schedule
                PaymentSchedule lastSchedule = paymentScheduleRepository
                                .findTopByContractIdOrderByPeriodEndDateDesc(contract.getId());

                if (lastSchedule == null) {
                        throw new BadRequestAlertException(
                                        "No existing payment schedule found",
                                        "Contract",
                                        "schedule_not_found");
                }

                // New schedules must start AFTER the last schedule
                LocalDate newStartDate = lastSchedule.getPeriodEndDate().plusDays(1);

                LocalDate contractEndDate = contract.getEndDate();

                // No period remaining
                if (newStartDate.isAfter(contractEndDate)) {

                        if (remainingAmount.compareTo(BigDecimal.ZERO) > 0) {
                                throw new BadRequestAlertException(
                                                "There is remaining contract value but no remaining contract period",
                                                "Contract",
                                                "no_remaining_period");
                        }

                        return;
                }

                // =====================================================
                // 4. Create NEW schedules for remaining period/value
                // =====================================================

                createRemainingPaymentSchedules(
                                contract,
                                newStartDate,
                                contractEndDate,
                                remainingAmount);
        }

        private void createRemainingPaymentSchedules(
                        Contract contract,
                        LocalDate startDate,
                        LocalDate endDate,
                        BigDecimal remainingAmount) {

                String paymentTerms = contract.getPaymentTerms();

                if (paymentTerms == null) {
                        throw new BadRequestAlertException(
                                        "Payment terms are required",
                                        "Contract",
                                        "payment_terms_required");
                }

                switch (paymentTerms.toUpperCase()) {

                        case "MONTHLY":
                                createRemainingMonthlySchedules(
                                                contract,
                                                startDate,
                                                endDate,
                                                remainingAmount);
                                break;

                        case "QUARTERLY":
                                createRemainingQuarterlySchedules(
                                                contract,
                                                startDate,
                                                endDate,
                                                remainingAmount);
                                break;

                        case "YEARLY":
                                createRemainingYearlySchedules(
                                                contract,
                                                startDate,
                                                endDate,
                                                remainingAmount);
                                break;

                        default:
                                throw new BadRequestAlertException(
                                                "Unsupported payment terms: " + paymentTerms,
                                                "Contract",
                                                "unsupported_payment_terms");
                }
        }

        private void createRemainingMonthlySchedules(
                        Contract contract,
                        LocalDate startDate,
                        LocalDate endDate,
                        BigDecimal remainingAmount) {

                if (startDate == null || endDate == null
                                || startDate.isAfter(endDate)) {
                        throw new BadRequestAlertException(
                                        "Invalid remaining payment schedule dates",
                                        "Contract",
                                        "invalid_schedule_dates");
                }

                List<PaymentSchedule> schedules = new ArrayList<>();

                int numberOfPeriods = 0;

                while (startDate.plusMonths(numberOfPeriods).isBefore(endDate)) {
                        numberOfPeriods++;
                }

                // Allow a single remaining schedule if both dates are equal.
                if (numberOfPeriods == 0) {
                        numberOfPeriods = 1;
                }

                BigDecimal periodAmount = remainingAmount.divide(
                                BigDecimal.valueOf(numberOfPeriods),
                                remainingAmount.scale(),
                                RoundingMode.HALF_UP);

                int periodNumber = getNextPeriodNumber(contract);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < numberOfPeriods; i++) {

                        LocalDate currentStart = startDate.plusMonths(i);
                        LocalDate nextPeriodStart = startDate.plusMonths(i + 1);

                        LocalDate periodEnd = nextPeriodStart.isBefore(endDate)
                                        ? nextPeriodStart.minusDays(1)
                                        : endDate;

                        BigDecimal amount = (i == numberOfPeriods - 1)
                                        ? remainingAmount.subtract(allocatedAmount)
                                        : periodAmount;

                        PaymentSchedule schedule = PaymentSchedule.builder()
                                        .contract(contract)
                                        .year(currentStart.getYear())
                                        .frequency("MONTHLY")
                                        .periodNumber(periodNumber)
                                        .periodName("MONTH_" + periodNumber)
                                        .periodStartDate(currentStart)
                                        .periodEndDate(periodEnd)
                                        .scheduledAmount(amount)
                                        .remainingAmount(amount)
                                        .paidAmount(BigDecimal.ZERO)
                                        .status(ScheduleStatus.APPROVED)
                                        .paymentStatus(PaymentStatus.UN_PAID)
                                        .paymentHasRequested(false)
                                        .build();

                        schedules.add(schedule);

                        allocatedAmount = allocatedAmount.add(amount);
                        periodNumber++;
                }

                paymentScheduleRepository.saveAll(schedules);

                log.info(
                                "Created {} remaining monthly schedules for contract {}",
                                schedules.size(),
                                contract.getId());
        }

        private void createRemainingQuarterlySchedules(
                        Contract contract,
                        LocalDate startDate,
                        LocalDate endDate,
                        BigDecimal remainingAmount) {

                createAmendPeriodicSchedules(
                                contract,
                                startDate,
                                endDate,
                                remainingAmount,
                                3,
                                "QUARTERLY",
                                "Q",
                                getNextPeriodNumber(contract));
        }

        // Yearly

        private void createRemainingYearlySchedules(
                        Contract contract,
                        LocalDate startDate,
                        LocalDate endDate,
                        BigDecimal remainingAmount) {

                createPeriodicSchedules(
                                contract,
                                startDate,
                                endDate,
                                remainingAmount,
                                12,
                                "YEARLY",
                                "YEAR_",
                                getNextPeriodNumber(contract));
        }

        private int getNextPeriodNumber(Contract contract) {

                PaymentSchedule lastSchedule = paymentScheduleRepository
                                .findTopByContractIdOrderByPeriodNumberDesc(
                                                contract.getId());

                if (lastSchedule == null) {
                        return 1;
                }

                return lastSchedule.getPeriodNumber() + 1;
        }

        @Override
        @Transactional
        public ContractResponseDto updateContract(Long id, ContractRequestDto requestDto) {

                Contract existingContract = contractRepository.findById(id)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Contract with ID " + id + " not found.",
                                                "Contract",
                                                "Contract_not_found"));

                // check before anything else
                if (existingContract.getStatus() != ContractStatus.PENDING) {
                        throw new BadRequestAlertException(
                                        "Only PENDING contracts can be updated",
                                        "Contract",
                                        "not_editable");
                }

                Vendor vendor = vendorRepository.findById(requestDto.getVendorId())
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Vendor not found",
                                                "Contract",
                                                "vendorNotFound"));

                // UPDATE CONTRACT FIELDS
                existingContract.setTitle(requestDto.getTitle());
                existingContract.setDescription(requestDto.getDescription());
                existingContract.setType(requestDto.getType());
                existingContract.setStartDate(requestDto.getStartDate());
                existingContract.setEndDate(requestDto.getEndDate());
                existingContract.setContractValue(requestDto.getContractValue());
                existingContract.setCurrency(requestDto.getCurrency());
                existingContract.setPaymentTerms(requestDto.getPaymentTerms());
                existingContract.setRemainingAmount(requestDto.getContractValue());
                // existingContract.setRequesterDepartment(requestDto.getRequesterDepartment());
                // existingContract.setRequesterWorkUnit(requestDto.getRequesterWorkUnit());
                existingContract.setVendor(vendor);

                Contract updatedContract = contractRepository.save(existingContract);

                // DELETE OLD DATA

                milestoneRepository.deleteByContractId(id);
                paymentScheduleRepository.deleteByContractId(id);

                // RECREATE NEW DATA

                createMilestones(updatedContract, requestDto);
                createPaymentSchedules(updatedContract, requestDto);
                // =========================
                // UPDATE EXISTING
                // DOCUMENT DESCRIPTIONS
                // =========================

                updateExistingDocumentDescriptions(requestDto);

                // =========================
                // UPLOAD NEW DOCUMENTS
                // =========================

                uploadAndAttachDocuments(
                                requestDto.getDocuments(),
                                requestDto.getDocumentDescriptions(),
                                updatedContract);
                return mapper.map(updatedContract, ContractResponseDto.class);
        }

        private void updateExistingDocumentDescriptions(
                        ContractRequestDto requestDto) {

                if (requestDto.getExistingDocumentIds() == null
                                || requestDto.getExistingDocumentIds().isEmpty()) {
                        return;
                }

                List<Long> documentIds = requestDto.getExistingDocumentIds();

                List<String> descriptions = requestDto.getExistingDocumentDescriptions();

                for (int i = 0; i < documentIds.size(); i++) {

                        Long documentId = documentIds.get(i);

                        ContractDocument document = documentRepository.findById(documentId)
                                        .orElseThrow(() -> new BadRequestAlertException(
                                                        "Contract document with ID "
                                                                        + documentId
                                                                        + " not found.",
                                                        "ContractDocument",
                                                        "document_not_found"));

                        String description = "";

                        if (descriptions != null
                                        && i < descriptions.size()
                                        && descriptions.get(i) != null) {

                                description = descriptions.get(i);
                        }

                        document.setDescription(description);

                        documentRepository.save(document);
                }
        }

        public Set<Long> getRequestedMilestoneIds(Long contractId) {
                return new HashSet<>(
                                paymentRequestAllocationRepository
                                                .findRequestedMilestoneIdsByContractId(contractId));
        }

        @Override
        @Transactional
        public ContractResponseDto updateDecision(Long id, ContractRequestDto requestDto) {

                Contract existingContract = contractRepository.findById(id)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Contract with ID " + id + " not found.",
                                                "Contract",
                                                "Contract_not_found"));

                // Update contract
                existingContract.setStatus(requestDto.getStatus());
                existingContract.setApprovedBy(auditorAware.getCurrentAuditor().get());
                existingContract.setApprovedDate(LocalDate.now());

                Contract updatedContract = contractRepository.save(existingContract);

                // Convert ContractStatus -> ScheduleStatus
                ScheduleStatus scheduleStatus;

                if (requestDto.getStatus() == ContractStatus.APPROVED) {
                        scheduleStatus = ScheduleStatus.APPROVED;
                } else if (requestDto.getStatus() == ContractStatus.REJECTED) {
                        scheduleStatus = ScheduleStatus.REJECTED;
                } else {
                        throw new BadRequestAlertException(
                                        "Invalid contract status.",
                                        "Contract",
                                        "invalid_status");
                }

                // Update milestones or payment schedules
                if ("MilestoneBased".equalsIgnoreCase(updatedContract.getPaymentTerms())) {
                        milestoneRepository.updateStatusByContractId(
                                        updatedContract.getId(),
                                        scheduleStatus);
                } else {
                        paymentScheduleRepository.updateStatusByContractId(
                                        updatedContract.getId(),
                                        scheduleStatus);
                }

                return mapper.map(updatedContract, ContractResponseDto.class);
        }

        @Override
        public boolean checkDuplicate(Long vendorId, String title, LocalDate startDate, LocalDate endDate) {
                return contractRepository
                                .existsByVendorIdAndTitleIgnoreCaseAndStartDate(
                                                vendorId,
                                                title,
                                                startDate,
                                                endDate);
        }

        private void redistributeUnlockedSchedules(
                        List<PaymentSchedule> unlockedSchedules,
                        BigDecimal remainingAmount) {

                if (unlockedSchedules == null || unlockedSchedules.isEmpty()) {
                        return;
                }

                BigDecimal amountPerSchedule = remainingAmount.divide(
                                BigDecimal.valueOf(unlockedSchedules.size()),
                                2,
                                RoundingMode.HALF_UP);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < unlockedSchedules.size(); i++) {

                        PaymentSchedule schedule = unlockedSchedules.get(i);

                        BigDecimal amount;

                        // Give the last schedule any rounding difference
                        if (i == unlockedSchedules.size() - 1) {
                                amount = remainingAmount.subtract(allocatedAmount);
                        } else {
                                amount = amountPerSchedule;
                        }

                        schedule.setScheduledAmount(amount);
                        schedule.setRemainingAmount(amount);
                        // Amended/current schedule must wait for approval
                        schedule.setStatus(ScheduleStatus.APPROVED);

                        // Since amendment creates a new approval cycle
                        schedule.setPaymentStatus(PaymentStatus.UN_PAID);
                        schedule.setPaymentHasRequested(false);

                        allocatedAmount = allocatedAmount.add(amount);

                }

                paymentScheduleRepository.saveAll(unlockedSchedules);
        }

        private List<AmendmentDocument> uploadAndAttachAmendmentDocuments(
                        List<MultipartFile> files,
                        List<String> descriptions,
                        ContractAmendment amendment) {

                List<AmendmentDocument> attachedDocuments = new ArrayList<>();

                if (files == null || files.isEmpty()) {
                        log.debug("No documents to attach to amendment: {}", amendment.getId());
                        return attachedDocuments;
                }

                List<String> docDescriptions = descriptions != null
                                ? descriptions
                                : Collections.emptyList();

                for (int i = 0; i < files.size(); i++) {

                        MultipartFile file = files.get(i);

                        if (file == null || file.isEmpty()) {
                                log.warn("Skipping empty amendment document at index {}", i);
                                continue;
                        }

                        try {
                                // Upload the file to Alfresco
                                String alfrescoDocumentId = alfrescoService.uploadFileToAlfresco(file);

                                // Determine document description
                                String description = (i < docDescriptions.size()
                                                && StringUtils.hasText(docDescriptions.get(i)))
                                                                ? docDescriptions.get(i)
                                                                : file.getOriginalFilename();

                                AmendmentDocument document = AmendmentDocument.builder()
                                                .alfrescoDocumentId(alfrescoDocumentId)
                                                .fileName(file.getOriginalFilename())
                                                .fileSize(file.getSize())
                                                .contentType(file.getContentType())
                                                .uploadedAt(LocalDateTime.now())
                                                .description(description)
                                                .amendment(amendment)
                                                .build();

                                AmendmentDocument savedDocument = amendmentDocumentRepository.save(document);

                                amendment.addDocument(savedDocument);

                                attachedDocuments.add(savedDocument);

                                log.info(
                                                "Amendment document uploaded successfully. Amendment ID: {}, Document ID: {}",
                                                amendment.getId(),
                                                savedDocument.getId());

                        } catch (BadRequestAlertException e) {

                                log.warn(
                                                "Amendment document upload rejected for '{}': {}",
                                                file.getOriginalFilename(),
                                                e.getMessage());

                                throw new BadRequestAlertException(
                                                "The file '" + file.getOriginalFilename()
                                                                + "' already exists. Please choose a different file.",
                                                "AmendmentDocument",
                                                "document.already.exists");

                        } catch (Exception e) {

                                log.error(
                                                "Failed to upload amendment document '{}'",
                                                file.getOriginalFilename(),
                                                e);

                                throw new BadRequestAlertException(
                                                "Unable to upload the file '"
                                                                + file.getOriginalFilename()
                                                                + "'. Please try again.",
                                                "AmendmentDocument",
                                                "document.upload.failed");
                        }
                }

                return attachedDocuments;
        }

        private void snapshotContractDocuments(
                        Contract contract,
                        ContractHistory history) {

                if (contract.getDocuments() == null ||
                                contract.getDocuments().isEmpty()) {
                        return;
                }

                for (ContractDocument document : contract.getDocuments()) {

                        if (document.getAlfrescoDocumentId() == null ||
                                        document.getFileName() == null) {
                                throw new BadRequestAlertException(
                                                "Cannot create contract history: a contract document is missing required information.",
                                                "ContractHistoryDocument",
                                                "invalid_history_document");
                        }

                        ContractHistoryDocument historyDocument = ContractHistoryDocument.builder()
                                        .alfrescoDocumentId(document.getAlfrescoDocumentId())
                                        .fileName(document.getFileName())
                                        .fileSize(document.getFileSize())
                                        .contentType(document.getContentType())
                                        .uploadedAt(
                                                        document.getUploadedAt() != null
                                                                        ? document.getUploadedAt()
                                                                        : LocalDateTime.now())
                                        .description(document.getDescription())
                                        .build();

                        history.addDocument(historyDocument);
                }
        }

        private ContractAmendment getAmendment(
                        Long contractId,
                        Long amendmentId) {

                return contractAmendmentRepository
                                .findByIdAndContract_Id(amendmentId, contractId)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Amendment not found for this contract.",
                                                "ContractAmendment",
                                                "amendment_not_found"));
        }

        private String schedulePeriodKey(LocalDate startDate, LocalDate endDate) {
                return startDate + "|" + endDate;
        }

        @Override
        @Transactional
        public ContractAmendment updateAmendment(
                        Long contractId,
                        Long amendmentId,
                        ContractAmendmentRequestDto requestDto) {

                // 1. Find amendment
                ContractAmendment amendment = getAmendment(contractId, amendmentId);

                // 2. Only pending amendments can be updated
                if (amendment.getAmendmentStatus() != ContractAmendmentStatus.PENDING) {
                        throw new BadRequestAlertException(
                                        "Only pending amendments can be updated.",
                                        "ContractAmendment",
                                        "amendment_not_editable");
                }

                // 3. Validate request
                if (requestDto == null) {
                        throw new BadRequestAlertException(
                                        "Amendment details are required.",
                                        "ContractAmendment",
                                        "amendment_details_required");
                }

                // 4. Validate dates
                if (requestDto.getProposedStartDate() == null
                                || requestDto.getProposedEndDate() == null
                                || !requestDto.getProposedStartDate()
                                                .isBefore(requestDto.getProposedEndDate())) {

                        throw new BadRequestAlertException(
                                        "Contract end date must be after start date.",
                                        "ContractAmendment",
                                        "invalid_contract_dates");
                }

                // 5. Validate contract value
                if (requestDto.getProposedContractValue() == null
                                || requestDto.getProposedContractValue()
                                                .compareTo(BigDecimal.ZERO) <= 0) {

                        throw new BadRequestAlertException(
                                        "Contract value must be greater than zero.",
                                        "ContractAmendment",
                                        "invalid_contract_value");
                }

                // 6. Validate payment terms
                if (!StringUtils.hasText(requestDto.getProposedPaymentTerms())) {
                        throw new BadRequestAlertException(
                                        "Payment terms are required.",
                                        "ContractAmendment",
                                        "payment_terms_required");
                }

                String paymentTerms = requestDto.getProposedPaymentTerms().trim();

                boolean validPaymentTerms = paymentTerms.equalsIgnoreCase("MONTHLY")
                                || paymentTerms.equalsIgnoreCase("QUARTERLY")
                                || paymentTerms.equalsIgnoreCase("YEARLY")
                                || paymentTerms.equalsIgnoreCase("MilestoneBased");

                if (!validPaymentTerms) {
                        throw new BadRequestAlertException(
                                        "Unsupported payment terms: " + paymentTerms,
                                        "ContractAmendment",
                                        "invalid_payment_terms");
                }

                // 7. Resolve proposed vendor
                Vendor vendor = requestDto.getProposedVendorId() != null
                                ? getVendor(requestDto.getProposedVendorId())
                                : amendment.getProposedVendor();

                // 8. Update ONLY the amendment's proposed contract details
                amendment.setProposedTitle(requestDto.getProposedTitle());
                amendment.setProposedDescription(requestDto.getProposedDescription());
                amendment.setProposedType(requestDto.getProposedType());
                amendment.setProposedStartDate(requestDto.getProposedStartDate());
                amendment.setProposedEndDate(requestDto.getProposedEndDate());
                amendment.setProposedContractValue(requestDto.getProposedContractValue());
                amendment.setProposedCurrency(requestDto.getProposedCurrency());
                amendment.setProposedPaymentTerms(paymentTerms);
                amendment.setProposedRequesterDepartment(
                                requestDto.getProposedRequesterDepartment());
                amendment.setProposedRequesterWorkUnit(
                                requestDto.getProposedRequesterWorkUnit());
                amendment.setProposedVendor(vendor);

                // 9. Update amendment reason when supplied
                if (StringUtils.hasText(requestDto.getAmendmentReason())) {
                        amendment.setAmendmentReason(
                                        requestDto.getAmendmentReason().trim());
                }

                // 10. Save amendment request only
                return contractAmendmentRepository.save(amendment);
        }

        @Override
        @Transactional
        public ContractAmendment rejectAmendment(
                        Long contractId,
                        Long amendmentId,
                        String decidedBy,
                        String rejectionReason) {

                ContractAmendment amendment = getAmendment(contractId, amendmentId);

                if (amendment.getAmendmentStatus() != ContractAmendmentStatus.PENDING) {
                        throw new BadRequestAlertException(
                                        "Only pending amendments can be rejected.",
                                        "ContractAmendment",
                                        "amendment_not_pending");
                }

                if (!StringUtils.hasText(decidedBy)) {
                        throw new BadRequestAlertException(
                                        "Checker information is required.",
                                        "ContractAmendment",
                                        "decided_by_required");
                }

                if (!StringUtils.hasText(rejectionReason)) {
                        throw new BadRequestAlertException(
                                        "Rejection reason is required.",
                                        "ContractAmendment",
                                        "rejection_reason_required");
                }

                amendment.setAmendmentStatus(ContractAmendmentStatus.REJECTED);
                amendment.setDecidedBy(decidedBy);
                amendment.setDecisionDate(LocalDateTime.now());
                amendment.setRejectionReason(rejectionReason.trim());

                return contractAmendmentRepository.save(amendment);
        }

        @Override
        @Transactional
        public ContractAmendment cancelAmendment(
                        Long contractId,
                        Long amendmentId,
                        String cancelledBy) {

                ContractAmendment amendment = getAmendment(contractId, amendmentId);

                if (amendment.getAmendmentStatus() != ContractAmendmentStatus.PENDING) {
                        throw new BadRequestAlertException(
                                        "Only pending amendments can be cancelled.",
                                        "ContractAmendment",
                                        "amendment_not_pending");
                }

                if (!StringUtils.hasText(cancelledBy)) {
                        throw new BadRequestAlertException(
                                        "Cancelled by information is required.",
                                        "ContractAmendment",
                                        "cancelled_by_required");
                }

                amendment.setAmendmentStatus(ContractAmendmentStatus.CANCELLED);
                amendment.setDecidedBy(cancelledBy);
                amendment.setDecisionDate(LocalDateTime.now());

                return contractAmendmentRepository.save(amendment);
        }

        private void createProposedPaymentSchedules(
                        ContractAmendment amendment,
                        Map<String, Long> originalScheduleIdsByPeriod) {

                LocalDate startDate = amendment.getProposedStartDate();
                LocalDate endDate = amendment.getProposedEndDate();

                BigDecimal contractValue = amendment.getProposedContractValue();

                String paymentTerms = amendment.getProposedPaymentTerms() == null
                                ? ""
                                : amendment.getProposedPaymentTerms().trim().toUpperCase();

                if (startDate == null || endDate == null || !startDate.isBefore(endDate)) {
                        throw new BadRequestAlertException(
                                        "Contract end date must be after start date.",
                                        "ContractAmendment",
                                        "invalid_contract_dates");
                }

                if (contractValue == null
                                || contractValue.compareTo(BigDecimal.ZERO) <= 0) {

                        throw new BadRequestAlertException(
                                        "Contract value must be greater than zero.",
                                        "ContractAmendment",
                                        "invalid_contract_value");
                }

                int intervalMonths;

                switch (paymentTerms) {
                        case "MONTHLY":
                                intervalMonths = 1;
                                break;

                        case "QUARTERLY":
                                intervalMonths = 3;
                                break;

                        case "YEARLY":
                                intervalMonths = 12;
                                break;

                        default:
                                throw new BadRequestAlertException(
                                                "Unsupported payment terms: " + paymentTerms,
                                                "ContractAmendment",
                                                "invalid_payment_terms");
                }

                // Generate proposed period start dates.
                List<LocalDate> periodStarts = new ArrayList<>();

                int periodIndex = 0;

                while (startDate.plusMonths((long) periodIndex * intervalMonths)
                                .isBefore(endDate)) {

                        periodStarts.add(
                                        startDate.plusMonths((long) periodIndex * intervalMonths));

                        periodIndex++;
                }

                int numberOfPeriods = periodStarts.size();

                if (numberOfPeriods == 0) {
                        throw new BadRequestAlertException(
                                        "No payment periods could be generated.",
                                        "ContractAmendment",
                                        "no_payment_periods");
                }

                BigDecimal periodAmount = contractValue.divide(
                                BigDecimal.valueOf(numberOfPeriods),
                                2,
                                RoundingMode.HALF_UP);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < numberOfPeriods; i++) {

                        LocalDate periodStart = periodStarts.get(i);

                        LocalDate nextPeriodStart = startDate.plusMonths(
                                        (long) (i + 1) * intervalMonths);

                        LocalDate periodEnd = nextPeriodStart.isBefore(endDate)
                                        ? nextPeriodStart.minusDays(1)
                                        : endDate;

                        BigDecimal amount = (i == numberOfPeriods - 1)
                                        ? contractValue.subtract(allocatedAmount)
                                        : periodAmount;

                        String periodName;

                        switch (paymentTerms) {
                                case "MONTHLY":
                                        periodName = "MONTH_" + (i + 1);
                                        break;

                                case "QUARTERLY":
                                        periodName = "Q" + (i + 1);
                                        break;

                                default:
                                        periodName = "YEAR_" + (i + 1);
                                        break;
                        }

                        // Preserve the original schedule reference only when
                        // the proposed period exactly matches the old period.
                        String periodKey = schedulePeriodKey(periodStart, periodEnd);

                        Long originalScheduleId = originalScheduleIdsByPeriod != null
                                        ? originalScheduleIdsByPeriod.get(periodKey)
                                        : null;

                        allocatedAmount = allocatedAmount.add(amount);
                }
        }

        @Override
        @Transactional(rollbackFor = Exception.class)
        public ContractAmendment approveAmendment(
                        Long contractId,
                        Long amendmentId,
                        String decidedBy) {

                // =========================================================
                // 1. LOAD AND VALIDATE AMENDMENT
                // =========================================================

                ContractAmendment amendment = getAmendment(contractId, amendmentId);

                if (amendment.getAmendmentStatus() != ContractAmendmentStatus.PENDING) {
                        throw new BadRequestAlertException(
                                        "Only pending amendments can be approved.",
                                        "ContractAmendment",
                                        "amendment_not_pending");
                }

                if (!StringUtils.hasText(decidedBy)) {
                        throw new BadRequestAlertException(
                                        "Decided by is required.",
                                        "ContractAmendment",
                                        "decided_by_required");
                }

                if (!StringUtils.hasText(amendment.getSubmittedBy())) {
                        throw new BadRequestAlertException(
                                        "Amendment submitter information is missing.",
                                        "ContractAmendment",
                                        "submitted_by_required");
                }

                // Maker-checker validation
                if (amendment.getSubmittedBy().trim()
                                .equalsIgnoreCase(decidedBy.trim())) {

                        throw new BadRequestAlertException(
                                        "You cannot approve an amendment that you submitted.",
                                        "ContractAmendment",
                                        "maker_cannot_approve_own_amendment");
                }

                // =========================================================
                // 2. LOAD AND VALIDATE ORIGINAL CONTRACT
                // =========================================================

                Contract contract = contractRepository.findById(contractId)
                                .orElseThrow(() -> new BadRequestAlertException(
                                                "Contract not found.",
                                                "Contract",
                                                "contract_not_found"));

                if (contract.getStatus() != ContractStatus.APPROVED) {
                        throw new BadRequestAlertException(
                                        "Only approved contracts can receive an approved amendment.",
                                        "ContractAmendment",
                                        "contract_not_approved");
                }

                // =========================================================
                // 3. VALIDATE PROPOSED VALUES
                // =========================================================

                if (amendment.getProposedStartDate() == null
                                || amendment.getProposedEndDate() == null
                                || !amendment.getProposedStartDate()
                                                .isBefore(amendment.getProposedEndDate())) {

                        throw new BadRequestAlertException(
                                        "Invalid proposed contract dates.",
                                        "ContractAmendment",
                                        "invalid_contract_dates");
                }

                BigDecimal proposedContractValue = amendment.getProposedContractValue();

                if (proposedContractValue == null
                                || proposedContractValue.compareTo(BigDecimal.ZERO) <= 0) {

                        throw new BadRequestAlertException(
                                        "Proposed contract value must be greater than zero.",
                                        "ContractAmendment",
                                        "invalid_contract_value");
                }

                BigDecimal totalPaid = contract.getTotalPaidAmount() != null
                                ? contract.getTotalPaidAmount()
                                : BigDecimal.ZERO;

                if (proposedContractValue.compareTo(totalPaid) < 0) {
                        throw new BadRequestAlertException(
                                        "The proposed contract value cannot be less than the amount already paid.",
                                        "ContractAmendment",
                                        "contract_value_less_than_paid");
                }

                String oldPaymentTerms = contract.getPaymentTerms();
                String newPaymentTerms = amendment.getProposedPaymentTerms();

                if (!StringUtils.hasText(newPaymentTerms)) {
                        throw new BadRequestAlertException(
                                        "Proposed payment terms are required.",
                                        "ContractAmendment",
                                        "payment_terms_required");
                }

                boolean oldMilestoneBased = "MilestoneBased".equalsIgnoreCase(oldPaymentTerms);

                boolean newMilestoneBased = "MilestoneBased".equalsIgnoreCase(newPaymentTerms);

                boolean paymentStructureChanged = oldMilestoneBased != newMilestoneBased;

                // =========================================================
                // 4. COMPARE OLD AND PROPOSED CONTRACT VALUES
                // =========================================================

                boolean valueChanged = contract.getContractValue() == null
                                || contract.getContractValue()
                                                .compareTo(proposedContractValue) != 0;

                boolean dateChanged = !Objects.equals(
                                contract.getStartDate(),
                                amendment.getProposedStartDate())
                                || !Objects.equals(
                                                contract.getEndDate(),
                                                amendment.getProposedEndDate());

                boolean currencyChanged = !Objects.equals(
                                contract.getCurrency(),
                                amendment.getProposedCurrency());

                boolean paymentTermsChanged = !Objects.equals(oldPaymentTerms, newPaymentTerms);

                boolean proposedMilestonesExist = amendment.getProposedMilestones() != null
                                && !amendment.getProposedMilestones().isEmpty();

                // Used to determine whether financial history is required.
                boolean financialChange = valueChanged
                                || dateChanged
                                || currencyChanged
                                || paymentTermsChanged
                                || proposedMilestonesExist;

                // Used to determine whether payment records must be recalculated.
                // Currency-only changes do not require payment-plan regeneration.
                boolean paymentPlanChanged = valueChanged
                                || dateChanged
                                || paymentTermsChanged
                                || proposedMilestonesExist;

                // =========================================================
                // 5. LOAD EXISTING PAYMENT RECORDS
                // =========================================================

                List<PaymentSchedule> existingSchedules = paymentScheduleRepository.findByContractId(contractId);

                List<Milestone> existingMilestones = milestoneRepository.findEntityByContractId(contractId);

                if (existingSchedules == null) {
                        existingSchedules = new ArrayList<>();
                }

                if (existingMilestones == null) {
                        existingMilestones = new ArrayList<>();
                }

                // =========================================================
                // 6. IDENTIFY LOCKED PAYMENT RECORDS
                // =========================================================

                // Every schedule or milestone registered in PaymentRequestAllocation
                // is locked, regardless of payment request status.

                List<Long> requestedScheduleIds = paymentRequestAllocationRepository
                                .findRequestedScheduleIdsByContractId(contractId);

                List<Long> requestedMilestoneIds = paymentRequestAllocationRepository
                                .findRequestedMilestoneIdsByContractId(contractId);

                Set<Long> lockedSchedules = new HashSet<>(
                                requestedScheduleIds != null
                                                ? requestedScheduleIds
                                                : Collections.emptyList());

                Set<Long> lockedMilestones = new HashSet<>(
                                requestedMilestoneIds != null
                                                ? requestedMilestoneIds
                                                : Collections.emptyList());

                // Also lock schedules that have already received payments.
                for (PaymentSchedule schedule : existingSchedules) {

                        if (schedule == null || schedule.getId() == null) {
                                continue;
                        }

                        BigDecimal paidAmount = schedule.getPaidAmount() != null
                                        ? schedule.getPaidAmount()
                                        : BigDecimal.ZERO;

                        if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
                                lockedSchedules.add(schedule.getId());
                        }
                }

                // Also lock milestones that have already received payments.
                for (Milestone milestone : existingMilestones) {

                        if (milestone == null || milestone.getId() == null) {
                                continue;
                        }

                        BigDecimal paidAmount = milestone.getPaidAmount() != null
                                        ? milestone.getPaidAmount()
                                        : BigDecimal.ZERO;

                        if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
                                lockedMilestones.add(milestone.getId());
                        }
                }

                // =========================================================
                // 7. SAVE OLD CONTRACT HISTORY BEFORE MODIFICATION
                // =========================================================

                LocalDate amendmentDate = LocalDate.now();

                Integer historyVersion = contractHistoryRepository
                                .findMaxVersionByContractId(contractId)
                                .orElse(0) + 1;

                ContractHistory contractHistory = ContractHistory.from(
                                contract,
                                historyVersion,
                                amendmentDate);

                // Copy old contract documents into history.
                snapshotContractDocuments(contract, contractHistory);

                // Save the old contract snapshot.
                contractHistoryRepository.save(contractHistory);

                // =========================================================
                // 8. SAVE FINANCIAL HISTORY BEFORE RECALCULATION
                // =========================================================

                if (financialChange) {

                        if (!existingSchedules.isEmpty()) {

                                paymentScheduleHistoryRepository.saveAll(
                                                PaymentScheduleHistory.from(
                                                                existingSchedules,
                                                                historyVersion,
                                                                amendmentDate));
                        }

                        if (!existingMilestones.isEmpty()) {

                                milestoneHistoryRepository.saveAll(
                                                MilestoneHistory.from(
                                                                existingMilestones,
                                                                historyVersion,
                                                                amendmentDate));
                        }
                }

                // =========================================================
                // 9. APPLY PROPOSED CONTRACT VALUES
                // =========================================================

                contract.setTitle(amendment.getProposedTitle());
                contract.setDescription(amendment.getProposedDescription());
                contract.setType(amendment.getProposedType());

                contract.setStartDate(amendment.getProposedStartDate());
                contract.setEndDate(amendment.getProposedEndDate());

                contract.setContractValue(proposedContractValue);
                contract.setCurrency(amendment.getProposedCurrency());
                contract.setPaymentTerms(newPaymentTerms);

                contract.setRequesterWorkUnit(
                                amendment.getProposedRequesterWorkUnit());

                contract.setRequesterDepartment(
                                amendment.getProposedRequesterDepartment());

                contract.setVendor(amendment.getProposedVendor());

                contract.setTotalPaidAmount(totalPaid);

                contract.setRemainingAmount(
                                proposedContractValue.subtract(totalPaid));

                // =========================================================
                // 10. RECALCULATE PAYMENT STRUCTURE WHEN REQUIRED
                // =========================================================

                if (paymentPlanChanged) {

                        if (newMilestoneBased) {

                                applyAmendedMilestones(
                                                contract,
                                                amendment,
                                                existingMilestones,
                                                lockedMilestones,
                                                existingSchedules,
                                                lockedSchedules,
                                                paymentStructureChanged);

                        } else {

                                applyAmendedPaymentSchedules(
                                                contract,
                                                amendment,
                                                existingSchedules,
                                                lockedSchedules,
                                                existingMilestones,
                                                lockedMilestones,
                                                paymentStructureChanged);
                        }
                }

                // IMPORTANT:
                // Do not clear paymentSchedules or milestones here.
                // Existing locked records must remain attached to the contract,
                // including when changing from schedules to milestones or vice versa.

                // =========================================================
                // 11. ATTACH APPROVED AMENDMENT DOCUMENTS
                // =========================================================

                if (contract.getDocuments() != null) {

                        // Make a copy to avoid modifying the collection while iterating.
                        List<ContractDocument> oldDocuments = new ArrayList<>(contract.getDocuments());

                        for (ContractDocument oldDocument : oldDocuments) {
                                contract.removeDocument(oldDocument);
                        }
                }

                // Attach the approved amendment documents as the new active documents.
                if (amendment.getDocuments() != null) {

                        for (AmendmentDocument amendmentDocument : amendment.getDocuments()) {

                                ContractDocument contractDocument = ContractDocument.builder()
                                                .alfrescoDocumentId(
                                                                amendmentDocument.getAlfrescoDocumentId())
                                                .fileName(amendmentDocument.getFileName())
                                                .fileSize(amendmentDocument.getFileSize())
                                                .contentType(amendmentDocument.getContentType())
                                                .uploadedAt(amendmentDocument.getUploadedAt())
                                                .description(amendmentDocument.getDescription())
                                                .build();

                                contract.addDocument(contractDocument);
                        }
                }

                // =========================================================
                // 12. SAVE UPDATED CONTRACT
                // =========================================================

                contractRepository.save(contract);

                // =========================================================
                // 13. MARK AMENDMENT APPROVED LAST
                // =========================================================

                amendment.setAmendmentStatus(
                                ContractAmendmentStatus.APPROVED);

                amendment.setDecidedBy(decidedBy.trim());
                amendment.setDecisionDate(LocalDateTime.now());

                return contractAmendmentRepository.save(amendment);
        }

        private void applyAmendedPaymentSchedules(
                        Contract contract,
                        ContractAmendment amendment,
                        List<PaymentSchedule> existingSchedules,
                        Set<Long> lockedScheduleIds,
                        List<Milestone> existingMilestones,
                        Set<Long> lockedMilestoneIds,
                        boolean paymentStructureChanged) {

                if (existingSchedules == null) {
                        existingSchedules = new ArrayList<>();
                }

                if (existingMilestones == null) {
                        existingMilestones = new ArrayList<>();
                }

                if (lockedScheduleIds == null) {
                        lockedScheduleIds = new HashSet<>();
                } else {
                        lockedScheduleIds = new HashSet<>(lockedScheduleIds);
                }

                if (lockedMilestoneIds == null) {
                        lockedMilestoneIds = new HashSet<>();
                } else {
                        lockedMilestoneIds = new HashSet<>(lockedMilestoneIds);
                }

                // 1. Identify every locked record, including partially paid records.
                addLockedPaymentRecords(
                                existingSchedules,
                                lockedScheduleIds,
                                existingMilestones,
                                lockedMilestoneIds);

                // 2. Calculate full committed amount.
                BigDecimal lockedCommitment = calculateLockedCommitment(
                                existingSchedules,
                                lockedScheduleIds,
                                existingMilestones,
                                lockedMilestoneIds);

                BigDecimal contractValue = contract.getContractValue();

                if (contractValue == null || contractValue.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new BadRequestAlertException(
                                        "Contract value must be greater than zero.",
                                        "ContractAmendment",
                                        "invalid_contract_value");
                }

                if (lockedCommitment.compareTo(contractValue) > 0) {
                        throw new BadRequestAlertException(
                                        "The proposed contract value cannot be less than the full amount committed to locked payment records.",
                                        "ContractAmendment",
                                        "locked_commitment_exceeds_contract_value");
                }

                // 3. Calculate the amount that needs new schedules.
                BigDecimal amountToSchedule = contractValue.subtract(lockedCommitment);

                // 4. Remove old unlocked schedules.
                // Locked schedules remain untouched.
                for (PaymentSchedule schedule : new ArrayList<>(existingSchedules)) {

                        if (schedule == null || schedule.getId() == null) {
                                continue;
                        }

                        if (!lockedScheduleIds.contains(schedule.getId())) {
                                contract.getPaymentSchedules().remove(schedule);
                        }
                }

                // 5. If converting from milestones to payment schedules,
                // remove only unlocked milestones.
                if (paymentStructureChanged) {

                        for (Milestone milestone : new ArrayList<>(existingMilestones)) {

                                if (milestone == null || milestone.getId() == null) {
                                        continue;
                                }

                                if (!lockedMilestoneIds.contains(milestone.getId())) {
                                        contract.getMilestones().remove(milestone);
                                }
                        }
                }

                // 6. No new schedules are required if locked records cover
                // the entire contract value.
                if (amountToSchedule.compareTo(BigDecimal.ZERO) == 0) {
                        return;
                }

                // 7. Generate schedule periods based on approved payment terms.
                List<PaymentSchedule> generatedSchedules = generateAmendedPaymentSchedules(
                                contract,
                                amountToSchedule);

                if (generatedSchedules == null || generatedSchedules.isEmpty()) {
                        throw new BadRequestAlertException(
                                        "No payment schedules could be generated for the amended contract.",
                                        "ContractAmendment",
                                        "payment_schedule_generation_failed");
                }

                // 8. Validate generated total.
                BigDecimal generatedTotal = generatedSchedules.stream()
                                .map(PaymentSchedule::getScheduledAmount)
                                .filter(Objects::nonNull)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                if (generatedTotal.compareTo(amountToSchedule) != 0) {
                        throw new BadRequestAlertException(
                                        "Generated payment schedules do not equal the uncovered contract amount. Required: "
                                                        + amountToSchedule + ", Generated: " + generatedTotal,
                                        "ContractAmendment",
                                        "schedule_total_mismatch");
                }

                // 9. Attach generated schedules to the contract.
                if (contract.getPaymentSchedules() == null) {
                        contract.setPaymentSchedules(new ArrayList<>());
                }

                for (PaymentSchedule schedule : generatedSchedules) {
                        schedule.setContract(contract);
                        contract.getPaymentSchedules().add(schedule);
                }
        }

        private List<PaymentSchedule> generateAmendedPaymentSchedules(
                        Contract contract,
                        BigDecimal amountToSchedule) {

                List<PaymentSchedule> schedules = new ArrayList<>();

                LocalDate startDate = contract.getStartDate();
                LocalDate endDate = contract.getEndDate();

                if (startDate == null || endDate == null || !startDate.isBefore(endDate)) {
                        throw new BadRequestAlertException(
                                        "Invalid contract dates for payment schedule generation.",
                                        "ContractAmendment",
                                        "invalid_schedule_dates");
                }

                if (amountToSchedule == null
                                || amountToSchedule.compareTo(BigDecimal.ZERO) <= 0) {
                        throw new BadRequestAlertException(
                                        "The amount to schedule must be greater than zero.",
                                        "ContractAmendment",
                                        "invalid_schedule_amount");
                }

                String paymentTerms = contract.getPaymentTerms();

                if (!StringUtils.hasText(paymentTerms)) {
                        throw new BadRequestAlertException(
                                        "Payment terms are required.",
                                        "ContractAmendment",
                                        "payment_terms_required");
                }

                int monthsPerPeriod;
                String frequency;

                switch (paymentTerms.trim().toUpperCase()) {

                        case "MONTHLY":
                                monthsPerPeriod = 1;
                                frequency = "MONTHLY";
                                break;

                        case "QUARTERLY":
                                monthsPerPeriod = 3;
                                frequency = "QUARTERLY";
                                break;

                        case "YEARLY":
                                monthsPerPeriod = 12;
                                frequency = "YEARLY";
                                break;

                        default:
                                throw new BadRequestAlertException(
                                                "Unsupported payment terms for schedule generation: "
                                                                + paymentTerms,
                                                "ContractAmendment",
                                                "unsupported_payment_terms");
                }

                /*
                 * Generate periods using the contract start date.
                 *
                 * The contract end date is treated as the exclusive boundary
                 * for period generation. This prevents an extra installment
                 * when the end date falls exactly on a payment anniversary.
                 */
                List<LocalDate[]> periods = new ArrayList<>();

                LocalDate periodStart = startDate;

                while (periodStart.isBefore(endDate)) {

                        LocalDate nextPeriodStart = periodStart.plusMonths(monthsPerPeriod);

                        LocalDate periodEnd = nextPeriodStart.minusDays(1);

                        if (periodEnd.isAfter(endDate)) {
                                periodEnd = endDate.minusDays(1);
                        }

                        periods.add(new LocalDate[] {
                                        periodStart,
                                        periodEnd
                        });

                        periodStart = nextPeriodStart;
                }

                if (periods.isEmpty()) {
                        throw new BadRequestAlertException(
                                        "No payment periods could be generated.",
                                        "ContractAmendment",
                                        "no_payment_periods");
                }

                // Divide the uncovered amount equally among the periods.
                BigDecimal baseAmount = amountToSchedule.divide(
                                BigDecimal.valueOf(periods.size()),
                                2,
                                RoundingMode.DOWN);

                BigDecimal allocatedAmount = BigDecimal.ZERO;

                for (int i = 0; i < periods.size(); i++) {

                        LocalDate periodStartDate = periods.get(i)[0];
                        LocalDate periodEndDate = periods.get(i)[1];

                        // Put any rounding difference into the final installment.
                        BigDecimal installmentAmount;

                        if (i == periods.size() - 1) {
                                installmentAmount = amountToSchedule.subtract(allocatedAmount);
                        } else {
                                installmentAmount = baseAmount;
                        }

                        allocatedAmount = allocatedAmount.add(installmentAmount);

                        PaymentSchedule schedule = PaymentSchedule.builder()
                                        .contract(contract)
                                        .year(periodStartDate.getYear())
                                        .frequency(frequency)
                                        .periodNumber(i + 1)
                                        .periodName(frequency + " " + (i + 1))
                                        .periodStartDate(periodStartDate)
                                        .periodEndDate(periodEndDate)
                                        .scheduledAmount(installmentAmount)
                                        .paidAmount(BigDecimal.ZERO)
                                        .remainingAmount(installmentAmount)
                                        .status(ScheduleStatus.APPROVED)
                                        .paymentStatus(PaymentStatus.UN_PAID)
                                        .build();

                        schedules.add(schedule);
                }

                return schedules;
        }

        private void applyAmendedMilestones(
                        Contract contract,
                        ContractAmendment amendment,
                        List<Milestone> existingMilestones,
                        Set<Long> lockedMilestoneIds,
                        List<PaymentSchedule> existingSchedules,
                        Set<Long> lockedScheduleIds,
                        boolean paymentStructureChanged) {

                if (existingMilestones == null) {
                        existingMilestones = new ArrayList<>();
                }

                if (existingSchedules == null) {
                        existingSchedules = new ArrayList<>();
                }

                lockedMilestoneIds = lockedMilestoneIds != null
                                ? new HashSet<>(lockedMilestoneIds)
                                : new HashSet<>();

                lockedScheduleIds = lockedScheduleIds != null
                                ? new HashSet<>(lockedScheduleIds)
                                : new HashSet<>();

                // Identify every locked schedule and milestone.
                addLockedPaymentRecords(
                                existingSchedules,
                                lockedScheduleIds,
                                existingMilestones,
                                lockedMilestoneIds);

                // Calculate commitments across BOTH record types.
                BigDecimal lockedCommitment = calculateLockedCommitment(
                                existingSchedules,
                                lockedScheduleIds,
                                existingMilestones,
                                lockedMilestoneIds);

                BigDecimal contractValue = contract.getContractValue();

                if (lockedCommitment.compareTo(contractValue) > 0) {
                        throw new BadRequestAlertException(
                                        "The contract value cannot be less than the total amount committed to locked payment records.",
                                        "ContractAmendment",
                                        "locked_commitment_exceeds_contract_value");
                }

                BigDecimal amountToSchedule = contractValue.subtract(lockedCommitment);

                List<AmendmentMilestone> proposedMilestones = amendment.getProposedMilestones();

                if (proposedMilestones == null) {
                        proposedMilestones = new ArrayList<>();
                }

                if (proposedMilestones.isEmpty()
                                && amountToSchedule.compareTo(BigDecimal.ZERO) > 0) {

                        throw new BadRequestAlertException(
                                        "Milestones must be provided for the amount not covered by locked records.",
                                        "ContractAmendment",
                                        "milestone_required");
                }

                Map<Long, Milestone> existingById = existingMilestones.stream()
                                .filter(m -> m.getId() != null)
                                .collect(Collectors.toMap(
                                                Milestone::getId,
                                                Function.identity()));

                Set<Long> processedOriginalIds = new HashSet<>();

                BigDecimal proposedTotal = BigDecimal.ZERO;

                // =========================================================
                // PROCESS PROPOSED MILESTONES
                // =========================================================

                for (AmendmentMilestone proposed : proposedMilestones) {

                        if (!StringUtils.hasText(proposed.getName())
                                        || proposed.getAmount() == null
                                        || proposed.getAmount()
                                                        .compareTo(BigDecimal.ZERO) <= 0) {

                                throw new BadRequestAlertException(
                                                "Every proposed milestone must have a name and a positive amount.",
                                                "ContractAmendment",
                                                "invalid_milestone");
                        }

                        if (proposed.getDueDate() == null
                                        || proposed.getDueDate().isBefore(contract.getStartDate())
                                        || proposed.getDueDate().isAfter(contract.getEndDate())) {

                                throw new BadRequestAlertException(
                                                "Invalid proposed milestone due date.",
                                                "ContractAmendment",
                                                "invalid_milestone_due_date");
                        }

                        proposedTotal = proposedTotal.add(proposed.getAmount());

                        Milestone existing = null;

                        // Match original milestone only when payment structure
                        // remains the same.
                        if (!paymentStructureChanged
                                        && proposed.getOriginalMilestoneId() != null) {

                                Long originalId = proposed.getOriginalMilestoneId();

                                if (!processedOriginalIds.add(originalId)) {
                                        throw new BadRequestAlertException(
                                                        "A milestone cannot be referenced more than once.",
                                                        "ContractAmendment",
                                                        "duplicate_original_milestone");
                                }

                                existing = existingById.get(originalId);

                                if (existing == null) {
                                        throw new BadRequestAlertException(
                                                        "A proposed milestone references an invalid original milestone.",
                                                        "ContractAmendment",
                                                        "original_milestone_not_found");
                                }

                                if (lockedMilestoneIds.contains(originalId)) {
                                        throw new BadRequestAlertException(
                                                        "Locked milestones are preserved automatically and must not be included in the proposed milestones.",
                                                        "ContractAmendment",
                                                        "locked_milestone_in_proposal");
                                }
                        }

                        // =====================================================
                        // CREATE NEW MILESTONE
                        // =====================================================

                        if (existing == null) {

                                Milestone newMilestone = Milestone.builder()
                                                .contract(contract)
                                                .name(proposed.getName())
                                                .description(proposed.getDescription())
                                                .dueDate(proposed.getDueDate())
                                                .amount(proposed.getAmount())
                                                .orderNo(proposed.getOrderNo())
                                                .calculationType(
                                                                proposed.getCalculationType() != null
                                                                                ? proposed.getCalculationType()
                                                                                : MilestoneCalculationType.FIXED_AMOUNT)
                                                .quantity(proposed.getQuantity())
                                                .unitRate(proposed.getUnitRate())
                                                .percentage(proposed.getPercentage())
                                                .paidAmount(BigDecimal.ZERO)
                                                .remainingAmount(proposed.getAmount())
                                                .status(ScheduleStatus.APPROVED)
                                                .paymentStatus(PaymentStatus.UN_PAID)
                                                .paymentHasRequested(false)
                                                .build();

                                contract.getMilestones().add(newMilestone);

                        } else {

                                // =================================================
                                // UPDATE EXISTING UNLOCKED MILESTONE
                                // =================================================

                                BigDecimal paidAmount = existing.getPaidAmount() != null
                                                ? existing.getPaidAmount()
                                                : BigDecimal.ZERO;

                                if (proposed.getAmount().compareTo(paidAmount) < 0) {
                                        throw new BadRequestAlertException(
                                                        "A proposed milestone amount cannot be less than its paid amount.",
                                                        "ContractAmendment",
                                                        "milestone_amount_less_than_paid");
                                }

                                existing.setName(proposed.getName());
                                existing.setDescription(proposed.getDescription());
                                existing.setDueDate(proposed.getDueDate());
                                existing.setAmount(proposed.getAmount());
                                existing.setOrderNo(proposed.getOrderNo());

                                existing.setCalculationType(
                                                proposed.getCalculationType() != null
                                                                ? proposed.getCalculationType()
                                                                : MilestoneCalculationType.FIXED_AMOUNT);

                                existing.setQuantity(proposed.getQuantity());
                                existing.setUnitRate(proposed.getUnitRate());
                                existing.setPercentage(proposed.getPercentage());

                                existing.setPaidAmount(paidAmount);
                                existing.setRemainingAmount(
                                                proposed.getAmount().subtract(paidAmount));

                                existing.setPaymentHasRequested(false);
                        }
                }

                // =========================================================
                // REMOVE OMITTED UNLOCKED MILESTONES
                // =========================================================

                for (Milestone existing : existingMilestones) {

                        if (lockedMilestoneIds.contains(existing.getId())) {
                                continue;
                        }

                        if (paymentStructureChanged
                                        || !processedOriginalIds.contains(existing.getId())) {

                                contract.getMilestones().remove(existing);
                        }
                }

                // =========================================================
                // REMOVE OLD UNLOCKED SCHEDULES DURING CONVERSION
                // =========================================================

                if (paymentStructureChanged) {

                        for (PaymentSchedule existing : existingSchedules) {

                                if (!lockedScheduleIds.contains(existing.getId())) {
                                        contract.getPaymentSchedules().remove(existing);
                                }
                        }
                }

                // =========================================================
                // VALIDATE PROPOSED TOTAL
                // =========================================================

                if (proposedTotal.compareTo(amountToSchedule) != 0) {

                        throw new BadRequestAlertException(
                                        "The total proposed milestone amounts must equal the contract value less the amount committed to locked schedules and milestones. Required: "
                                                        + amountToSchedule + ", Proposed: " + proposedTotal,
                                        "ContractAmendment",
                                        "milestone_total_mismatch");
                }
        }

        /**
         * Identifies payment schedules and milestones that must be preserved.
         *
         * A record is locked when:
         * 1. It has an active payment request, OR
         * 2. It has already received a payment, OR
         * 3. Its ID was supplied from the payment-request allocation query.
         */

        private void addLockedPaymentRecords(
                        List<PaymentSchedule> schedules,
                        Set<Long> lockedScheduleIds,
                        List<Milestone> milestones,
                        Set<Long> lockedMilestoneIds) {

                // Lock schedules that already have paid amounts.
                // Requested schedules are identified through PaymentRequestAllocation.
                if (schedules != null) {
                        for (PaymentSchedule schedule : schedules) {

                                if (schedule == null || schedule.getId() == null) {
                                        continue;
                                }

                                BigDecimal paidAmount = schedule.getPaidAmount() != null
                                                ? schedule.getPaidAmount()
                                                : BigDecimal.ZERO;

                                if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
                                        lockedScheduleIds.add(schedule.getId());
                                }
                        }
                }

                // Lock milestones that already have paid amounts.
                // Requested milestones are identified through PaymentRequestAllocation.
                if (milestones != null) {
                        for (Milestone milestone : milestones) {

                                if (milestone == null || milestone.getId() == null) {
                                        continue;
                                }

                                BigDecimal paidAmount = milestone.getPaidAmount() != null
                                                ? milestone.getPaidAmount()
                                                : BigDecimal.ZERO;

                                if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
                                        lockedMilestoneIds.add(milestone.getId());
                                }
                        }
                }
        }

        /**
         * Calculates the full financial commitment of all locked records.
         *
         * Important:
         * We count the full scheduled amount or milestone amount,
         * not only the amount already paid.
         */
        private BigDecimal calculateLockedCommitment(
                        List<PaymentSchedule> schedules,
                        Set<Long> lockedScheduleIds,
                        List<Milestone> milestones,
                        Set<Long> lockedMilestoneIds) {

                BigDecimal total = BigDecimal.ZERO;

                // Sum locked payment schedules
                for (PaymentSchedule schedule : schedules) {

                        if (schedule == null
                                        || schedule.getId() == null
                                        || !lockedScheduleIds.contains(schedule.getId())) {
                                continue;
                        }

                        BigDecimal amount = schedule.getScheduledAmount() != null
                                        ? schedule.getScheduledAmount()
                                        : BigDecimal.ZERO;

                        total = total.add(amount);
                }

                // Sum locked milestones
                for (Milestone milestone : milestones) {

                        if (milestone == null
                                        || milestone.getId() == null
                                        || !lockedMilestoneIds.contains(milestone.getId())) {
                                continue;
                        }

                        BigDecimal amount = milestone.getAmount() != null
                                        ? milestone.getAmount()
                                        : BigDecimal.ZERO;

                        total = total.add(amount);
                }

                return total;
        }

        private int compareAmounts(BigDecimal first, BigDecimal second) {

                BigDecimal firstValue = first != null ? first : BigDecimal.ZERO;
                BigDecimal secondValue = second != null ? second : BigDecimal.ZERO;

                return firstValue.compareTo(secondValue);
        }
}
