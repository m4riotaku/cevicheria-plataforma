package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.OrderItemStatus;
import com.cevicheria.platform.util.AmazonZone;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * IGV de las ventas. La carta muestra precios finales, así que el impuesto se separa del precio y no se suma encima.
 *
 * <p>Exonerado en la Amazonía si todos los locales activos están allí. En el resto del país, la micro y pequeña
 * empresa de restaurantes paga la tasa especial de la Ley 31556 (modificada por la 32219) y las demás, 18 %.
 * Las tasas incluyen el Impuesto de Promoción Municipal.</p>
 */
@Component
@RequiredArgsConstructor
public class SalesTax {
    /** Catálogo 07 de SUNAT: exonerado y gravado, operación onerosa. */
    static final String EXEMPT = "20";
    static final String TAXED = "10";
    static final BigDecimal GENERAL = new BigDecimal("0.18");
    private static final String SMALL_RESTAURANT = "IGV_MYPE_RESTAURANTES";
    private final EntityManager em;

    public static LocalDate today() {
        return LocalDate.now(ZoneId.of("America/Lima"));
    }

    public static BigDecimal smallRate(LocalDate date) {
        return date.getYear() <= 2026 ? new BigDecimal("0.105") : date.getYear() == 2027 ? new BigDecimal("0.15") : GENERAL;
    }

    public static BigDecimal generalRate() {
        return GENERAL;
    }

    public AmazonZone zone(Long businessId) {
        var zones = em.createQuery("select b from Branch b where b.business.id = :id and b.active = true", Branch.class)
                .setParameter("id", businessId).getResultList().stream()
                .map(b -> AmazonZone.of(b.getDepartment(), b.getProvince(), b.getDistrict())).toList();
        if (zones.contains(AmazonZone.GRAVADO)) return AmazonZone.GRAVADO;
        return zones.isEmpty() || zones.contains(AmazonZone.INCOMPLETO) ? AmazonZone.INCOMPLETO : AmazonZone.EXONERADO;
    }

    public boolean small(Long businessId) {
        var benefit = benefit(businessId);
        return benefit != null && benefit.isDeclared();
    }

    public void declareSmall(Business business, boolean value) {
        var benefit = benefit(business.getId());
        if (benefit == null) {
            if (!value) return;
            var type = em.createQuery("select t from TaxBenefits t where t.code = :code", TaxBenefits.class)
                    .setParameter("code", SMALL_RESTAURANT).getResultStream().findFirst().orElse(null);
            if (type == null) {
                type = new TaxBenefits(SMALL_RESTAURANT, "IGV reducido para micro y pequeñas empresas de restaurantes");
                em.persist(type);
            }
            benefit = new BusinessTaxBenefits(business, type, today());
            em.persist(benefit);
        }
        benefit.declare(value);
    }

    private BusinessTaxBenefits benefit(Long businessId) {
        return em.createQuery("select b from BusinessTaxBenefits b where b.business.id = :id and b.taxBenefit.code = :code order by b.id desc", BusinessTaxBenefits.class)
                .setParameter("id", businessId).setParameter("code", SMALL_RESTAURANT).setMaxResults(1).getResultStream().findFirst().orElse(null);
    }

    /** Fija en el plato la tasa que rige hoy. Sin ubicación completa no se calcula y queda sin tratamiento. */
    void assign(OrderItem line) {
        Long businessId = line.getBusiness().getId();
        AmazonZone zone = zone(businessId);
        if (zone == AmazonZone.INCOMPLETO) return;
        boolean exempt = zone == AmazonZone.EXONERADO;
        line.changeTaxTreatmentCode(exempt ? EXEMPT : TAXED);
        line.changeTaxRate(exempt ? BigDecimal.ZERO : small(businessId) ? smallRate(today()) : GENERAL);
    }

    /** Reparte el precio final del plato entre base e impuesto. */
    static void price(OrderItem line, BigDecimal total) {
        BigDecimal base = base(total, line.getTaxRate());
        line.changeAmounts(base, BigDecimal.ZERO, total.subtract(base), total);
    }

    /** Suma los platos vigentes y el envío, que lleva la misma tasa que los platos. {@code fee} es la tarifa final. */
    static void refresh(EntityManager em, CustomerOrder order, BigDecimal fee) {
        BigDecimal subtotal = BigDecimal.ZERO, discount = BigDecimal.ZERO, tax = BigDecimal.ZERO, rate = BigDecimal.ZERO;
        for (OrderItem line : em.createQuery("select i from OrderItem i where i.order.id = :id and i.status <> :cancelled", OrderItem.class)
                .setParameter("id", order.getId()).setParameter("cancelled", OrderItemStatus.ANULADO).getResultList()) {
            subtotal = subtotal.add(line.getSubtotal());
            discount = discount.add(line.getDiscount());
            tax = tax.add(line.getTax());
            if (line.getTaxRate() != null) rate = rate.max(line.getTaxRate());
        }
        BigDecimal feeBase = base(fee, rate);
        tax = tax.add(fee.subtract(feeBase));
        order.changeAmounts(subtotal, discount, tax, feeBase, subtotal.subtract(discount).add(tax).add(feeBase));
    }

    static BigDecimal base(BigDecimal total, BigDecimal rate) {
        return rate == null || rate.signum() == 0 ? total : total.divide(BigDecimal.ONE.add(rate), 2, RoundingMode.HALF_UP);
    }
}
