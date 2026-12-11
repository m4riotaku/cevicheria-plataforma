package com.cevicheria.platform.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDate;

/** Beneficio tributario que declara el negocio. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
public class BusinessTaxBenefits {
    public enum Status { PENDIENTE, VALIDADO, RECHAZADO, REVOCADO }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "business_id", nullable = false)
    private Business business;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tax_benefit_id", nullable = false)
    private TaxBenefits taxBenefit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDIENTE;

    @Column(nullable = false)
    private LocalDate validFrom;

    public BusinessTaxBenefits(Business business, TaxBenefits taxBenefit, LocalDate validFrom) {
        this.business = business;
        this.taxBenefit = taxBenefit;
        this.validFrom = validFrom;
    }

    public boolean isDeclared() {
        return status == Status.PENDIENTE || status == Status.VALIDADO;
    }

    public void declare(boolean value) {
        if (value != isDeclared()) status = value ? Status.PENDIENTE : Status.REVOCADO;
    }
}
