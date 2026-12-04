
package com.cevicheria.platform.model;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.CurrentTimestamp;
import org.hibernate.generator.EventType;

import com.cevicheria.platform.model.enums.EmployeeIncentiveType;
import com.cevicheria.platform.model.enums.EmployeeIncentiveCriterion;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED, onConstructor_ = @JsonCreator)
@Entity
public class EmployeeIncentive
{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "business_id")
    private Business business;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "employee_id")
    private Employee employee;

    @Enumerated(EnumType.STRING)
    private EmployeeIncentiveType type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_payment_id")
    private Payment sourcePayment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_item_id")
    private OrderItem orderItem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "commission_rule_id")
    private CommissionRule commissionRule;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_incentive_id")
    private EmployeeIncentive sourceIncentive;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "settlement_id")
    private EmployeeSettlement settlement;

    private LocalDate recordDate;

    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    private EmployeeIncentiveCriterion criterion;

    private String operationKey;

    private String notes;

    public EmployeeIncentive(Business business, Branch branch, Employee employee,
                             EmployeeIncentiveType type, LocalDate recordDate, BigDecimal amount,
                             EmployeeIncentiveCriterion criterion, String operationKey) {
        this.business = business;
        this.branch = branch;
        this.employee = employee;
        this.type = type;
        this.recordDate = recordDate;
        this.amount = amount;
        this.criterion = criterion;
        this.operationKey = operationKey;
    }

    @CurrentTimestamp(event = EventType.INSERT)
    @Setter(AccessLevel.NONE)
    private LocalDateTime createdAt;
}
