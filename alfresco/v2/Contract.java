package com.dashen.pcafs_backend.contract.entity;

import com.dashen.pcafs_backend.common.entity.Auditable;
import com.dashen.pcafs_backend.enums.ScheduleStatus;
import com.dashen.pcafs_backend.milestone.entity.Milestone;
import com.dashen.pcafs_backend.paymentRequest.entity.PaymentRequest;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.dashen.pcafs_backend.project.entity.Project;
import com.dashen.pcafs_backend.vendor.entity.Vendor;
import com.dashen.pcafs_backend.enums.ContractStatus;
import com.dashen.pcafs_backend.enums.PaymentStatus;
import jakarta.persistence.*;
@Entity
@Table(
    name = "contract",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_contract_number",
            columnNames = "contract_number"
        )
    }
)
@Getter
@Setter
//@ToString(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
@SuperBuilder

public class Contract extends Auditable implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "contract_number", unique = true, nullable = false, length = 20)
    private String contractNumber;

    private String title;
    private String description;
    private String type;
    private LocalDate startDate;
    private LocalDate endDate;
    private BigDecimal contractValue;
    private BigDecimal totalPaidAmount = BigDecimal.ZERO;
    
    private String currency;
    private String paymentTerms;
  
    private String requesterWorkUnit;
    private String requesterDepartment;

    @Enumerated(EnumType.STRING)
    private ContractStatus status; // PENDIND

    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus; // UN_PAID ,PARTIALLy_PAID, FULLY_PAID
    private BigDecimal remainingAmount; 
    private String remark;
    private Boolean isVersioned = true;

    @ManyToOne
    @JoinColumn(name = "vendor_id")
    private Vendor vendor;

    @OneToMany(mappedBy = "contract", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<PaymentSchedule> paymentSchedules = new ArrayList<>();

    @OneToMany(mappedBy = "contract", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Milestone> milestones = new ArrayList<>();

    @OneToMany(mappedBy = "contract")
    private List<PaymentRequest> paymentRequests = new ArrayList<>();
    @OneToMany
@JoinColumn(name = "contract_id", referencedColumnName = "id")
private List<ContractHistory> histories = new ArrayList<>();

 // ✅ One contract can have multiple documents
 @OneToMany(mappedBy = "contract", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
 private List<ContractDocument> documents = new ArrayList<>();
 
// Helper methods for managing documents
public void addDocument(ContractDocument document) {
    if (this.documents == null) {
        this.documents = new ArrayList<>();
    }
    this.documents.add(document);
    document.setContract(this);
}

public void removeDocument(ContractDocument document) {
    if (this.documents != null) {
        this.documents.remove(document);
        document.setContract(null);
    }
}

    @Override
    public String toString() {
        return String.format(
                "Contract{id=%d, contractNumber='%s', contractValue=%s, status=%s, vendorId=%d}",
                id,
                contractNumber,
                contractValue,
                status,
                vendor != null ? vendor.getId() : null
        );
    }

}
