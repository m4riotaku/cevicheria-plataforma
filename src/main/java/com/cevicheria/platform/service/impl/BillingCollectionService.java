package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.dto.ApplicationRequest;
import com.cevicheria.platform.dto.ApplicationView;
import com.cevicheria.platform.dto.CollectionRequest;
import com.cevicheria.platform.dto.CollectionView;
import com.cevicheria.platform.dto.MovementRequest;
import com.cevicheria.platform.dto.MovementView;
import com.cevicheria.platform.dto.PaymentRequest;
import com.cevicheria.platform.dto.PaymentView;
import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.model.enums.PaymentConcept;
import com.cevicheria.platform.model.enums.PaymentDirection;
import com.cevicheria.platform.service.BillingCashService;
import com.cevicheria.platform.service.BillingPaymentsService;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cobro atómico de una cuenta de venta. Antes el frontend hacía cuatro llamadas
 * (pago, verificación, movimiento, aplicación); si la última fallaba (por ejemplo,
 * dos cajeros cobrando la misma cuenta a la vez) quedaba un pago "huérfano" que
 * inflaba los ingresos. Aquí todo ocurre en una transacción.
 */
@Service
@RequiredArgsConstructor
public class BillingCollectionService {

    private final BillingPaymentsService payments;
    private final BillingCashService cash;
    private final jakarta.persistence.EntityManager em;

    // READ_COMMITTED: si otro cajero cobra o anula la misma cuenta a la vez, aquí se ve lo que ya guardó.
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public CollectionView collect(CollectionRequest r) {
        if (r == null || r.orderBillId() == null) throw new BadRequestException("Indica la cuenta que se cobra");
        if (r.operationKey() == null || r.operationKey().isBlank()) throw new BadRequestException("Falta la clave de la operación");
        String key = r.operationKey().trim();
        // Idempotente: si este mismo cobro ya se registró (se perdió la respuesta y el cajero reintenta),
        // se devuelve el resultado original en vez de cobrar otra vez.
        CollectionView previous = existing(r, key);
        if (previous != null) return previous;
        BigDecimal tip = r.tip() == null ? BigDecimal.ZERO : r.tip();
        PaymentView payment = payments.createPayment(new PaymentRequest(r.businessId(), r.branchId(), key,
                PaymentDirection.INGRESO, PaymentConcept.VENTA, r.paymentMethod(), r.financialAccountId(), r.cashShiftId(),
                r.customerId(), r.amount(), tip, r.amountReceived(), r.changeAmount(), r.externalReference(), null));
        payments.verifyPayment(r.businessId(), r.branchId(), payment.id());
        MovementView movement = cash.recordMovement(new MovementRequest(r.businessId(), r.branchId(), r.financialAccountId(),
                r.cashShiftId(), payment.id(), r.responsibleEmployeeId(), "INGRESO", r.amount().add(tip),
                r.concept() == null || r.concept().isBlank() ? "Cobro de venta" : r.concept().trim(), key + "-mov"));
        ApplicationView application = payments.createApplication(new ApplicationRequest(r.businessId(), r.branchId(),
                payment.id(), r.orderBillId(), null, null, r.amount(), key + "-app"));
        return new CollectionView(payments.payment(r.businessId(), r.branchId(), payment.id()), movement, application);
    }

    private CollectionView existing(CollectionRequest r, String key) {
        Long paymentId = em.createQuery("select p.id from Payment p where p.business.id = :b and p.operationKey = :k", Long.class)
                .setParameter("b", r.businessId()).setParameter("k", key).getResultStream().findFirst().orElse(null);
        if (paymentId == null) return null;
        Long applicationId = em.createQuery("select a.id from PaymentApplication a where a.payment.id = :p and a.applicationKey = :k", Long.class)
                .setParameter("p", paymentId).setParameter("k", key + "-app").getResultStream().findFirst().orElse(null);
        Long billId = applicationId == null ? null : em.createQuery(
                        "select a.orderBill.id from PaymentApplication a where a.id = :id", Long.class)
                .setParameter("id", applicationId).getSingleResult();
        if (applicationId == null || !r.orderBillId().equals(billId))
            throw new com.cevicheria.platform.handlerException.ResourceConflictException(
                    "Esa clave de operación ya se usó en otro cobro; actualiza la pantalla");
        Long movementId = em.createQuery("select m.id from CashMovement m where m.payment.id = :p", Long.class)
                .setParameter("p", paymentId).getResultStream().findFirst().orElse(null);
        return new CollectionView(payments.payment(r.businessId(), r.branchId(), paymentId),
                movementId == null ? null : cash.movement(r.businessId(), r.branchId(), movementId),
                payments.application(r.businessId(), r.branchId(), applicationId));
    }
}
