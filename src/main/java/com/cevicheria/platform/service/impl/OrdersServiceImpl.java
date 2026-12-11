package com.cevicheria.platform.service.impl;

import com.cevicheria.platform.dto.*;
import com.cevicheria.platform.handlerException.ResourceNotFoundException;
import com.cevicheria.platform.model.*;
import com.cevicheria.platform.model.enums.*;
import com.cevicheria.platform.model.id.*;
import com.cevicheria.platform.repository.*;
import com.cevicheria.platform.service.OrdersService;
import com.cevicheria.platform.service.InventoryOperationService;
import java.math.RoundingMode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OrdersServiceImpl implements OrdersService {
    private final OrdersSupport guard;
    private final SalesTax salesTax;
    private final InventoryOperationService inventoryOperations;
    private final EntityManager em;
    private final CustomerOrderRepository orders;
    private final OrderItemRepository items;
    private final DiningTableRepository tables;
    private final BranchProductRepository branchProducts;
    private final RecipeRepository recipes;
    private final RecipeIngredientRepository recipeIngredients;
    private final OrderItemModifierRepository modifiers;
    private final OrderItemRecipeSnapshotRepository snapshots;
    private final OrderItemRecipeSnapshotIngredientRepository snapshotIngredients;

    @Override
    public List<OrdersView> orders(Long b, Long br) {
        guard.read(b, br);
        guard.branch(b, br);
        return orders.findByBusinessIdAndBranchIdOrderByIdDesc(b, br).stream().map(this::view).toList();
    }

    @Override
    public OrdersView order(Long b, Long br, Long id) {
        guard.read(b, br);
        return view(localOrder(b, br, id));
    }

    @Override @Transactional
    public OrdersView createOrder(OrdersCreateRequest r) {
        guard.check(r != null, "Solicitud obligatoria");
        guard.write(r.businessId(), r.branchId(), "PEDIDOS");
        Business business = guard.business(r.businessId());
        Branch branch = guard.branch(r.businessId(), r.branchId());
        guard.check(r.number() != null && !r.number().isBlank(), "El número del pedido es obligatorio");
        guard.check(r.salesChannel() != null, "El canal de venta es obligatorio");
        String key = r.requestKey() == null || r.requestKey().isBlank()
                ? UUID.randomUUID().toString() : r.requestKey().trim();
        guard.conflict(orders.existsByBusinessIdAndRequestKey(r.businessId(), key), "La clave de solicitud ya fue utilizada");
        // El número lo propone la pantalla: si otro mozo ya lo tomó, se asigna el siguiente libre.
        String number = r.number().trim();
        if (orders.existsByBusinessIdAndBranchIdAndNumber(r.businessId(), r.branchId(), number))
            number = nextNumber(r.businessId(), r.branchId());
        guard.check(r.guestCount() == null || r.guestCount() > 0, "La cantidad de comensales debe ser positiva");
        guard.check(r.salesChannel() != SalesChannel.DELIVERY
                        || (r.deliveryAddress() != null && !r.deliveryAddress().isBlank()
                        && r.contactPhone() != null && !r.contactPhone().isBlank()),
                "Delivery requiere dirección y teléfono");
        guard.check(r.salesChannel() == SalesChannel.MESA || r.tableId() == null,
                "Solo pedidos de mesa pueden seleccionar una mesa");
        CustomerOrder order = new CustomerOrder(business, branch, number, key, r.salesChannel(), java.time.LocalDateTime.now());
        order.changeStatus(OrderStatus.ABIERTO);
        phone(r.contactPhone());
        applyOrderDetails(order, r.customerId(), r.guestCount(), r.contactName(), r.contactPhone(), r.deliveryAddress(), r.notes());
        if (r.waiterId() != null) order.changeWaiter(guard.employee(r.businessId(), r.branchId(), r.waiterId()));
        if (r.tableId() != null) {
            DiningTable table = em.find(DiningTable.class, r.tableId(), LockModeType.PESSIMISTIC_WRITE);
            if (table == null) throw new ResourceNotFoundException("DiningTable", "ID", r.tableId());
            guard.check(Objects.equals(table.getBusiness().getId(), r.businessId())
                    && Objects.equals(table.getBranch().getId(), r.branchId()), "Mesa de otra sucursal");
            guard.conflict(table.getStatus() != DiningTableStatus.DISPONIBLE, "La mesa no está disponible");
            guard.check(r.guestCount() == null || r.guestCount() <= table.getCapacity(),
                    "La cantidad de comensales supera la capacidad de la mesa");
            order.changeDiningTable(table);
            table.changeStatus(DiningTableStatus.OCUPADA);
        }
        return view(orders.saveAndFlush(order));
    }

    @Override @Transactional
    public OrdersView updateOrder(Long b, Long br, Long id, OrdersUpdateRequest r) {
        guard.check(r != null, "Solicitud obligatoria");
        guard.write(b, br, "PEDIDOS");
        CustomerOrder order = localOrder(b, br, id);
        editable(order);
        if (!Objects.equals(r.contactPhone(), order.getContactPhone())) phone(r.contactPhone());
        applyOrderDetails(order, r.customerId(), r.guestCount(), r.contactName(),
                r.contactPhone(), r.deliveryAddress(), r.notes());
        return view(order);
    }

    /** Envía a cocina lo que aún no se envió: la primera comanda o una ronda adicional. */
    @Override @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public OrdersView confirm(Long b, Long br, Long id) {
        guard.write(b, br, "PEDIDOS");
        CustomerOrder order = localOrder(b, br, id);
        openForItems(order);
        List<OrderItem> lines = items.findByBusinessIdAndBranchIdAndOrderIdOrderByIdAsc(b, br, id).stream()
                .filter(i -> i.getStatus() == OrderItemStatus.PENDIENTE).toList();
        guard.check(!lines.isEmpty(), "Agrega al menos un producto antes de enviarlo a cocina");
        for (OrderItem line : lines) {
            line.changeStatus(OrderItemStatus.CONFIRMADO);
            line.changeConfirmedAt(java.time.LocalDateTime.now());
            createRecipeSnapshot(b, br, line);
        }
        boolean first = order.getStatus() == OrderStatus.ABIERTO;
        inventoryOperations.consumeOrder(order, lines, first ? "VENTA:" + id : "VENTA:" + id + ":" + lines.getFirst().getId());
        if (first) order.changeStatus(OrderStatus.CONFIRMADO);
        else if (order.getStatus() != OrderStatus.CONFIRMADO) order.changeStatus(OrderStatus.PREPARANDO);
        return view(order);
    }

    private void createRecipeSnapshot(Long b, Long br, OrderItem line) {
        Recipe recipe = line.getRecipe();
        if (recipe == null) return;
        var key = new OrderItemRecipeSnapshotId(b, br, line.getId());
        guard.conflict(snapshots.existsById(key), "La receta ya fue congelada para este detalle");
        OrderItemRecipeSnapshot snapshot = new OrderItemRecipeSnapshot(line.getBusiness(), line.getBranch(),
                line, recipe.getVersion(), recipe.getServings(), recipe.getYieldRatio(), recipe.getInstructions());
        snapshots.saveAndFlush(snapshot);
        for (RecipeIngredient part : recipeIngredients.findByBusinessIdAndRecipeId(b, recipe.getId())) {
            Ingredient ingredient = part.getIngredient();
            snapshotIngredients.save(new OrderItemRecipeSnapshotIngredient(line.getBusiness(), line.getBranch(),
                    line, ingredient, ingredient.getName(), ingredient.getBaseUnit(), part.getBaseQuantity()
                    .divide(recipe.getServings().multiply(recipe.getYieldRatio()), 6, RoundingMode.HALF_UP)));
        }
    }

    @Override @Transactional
    public OrdersView close(Long b, Long br, Long id) {
        guard.write(b, br, "PEDIDOS");
        CustomerOrder order = localOrder(b, br, id);
        if (order.getStatus() == OrderStatus.CERRADO) return view(order);
        guard.check(order.getStatus() == OrderStatus.ENTREGADO, "Primero entrega todos los productos");
        em.lock(order, LockModeType.PESSIMISTIC_WRITE);
        if (order.getSalesChannel() == SalesChannel.DELIVERY) {
            Long delivered = em.createQuery("select count(d) from Delivery d where d.order.id = :id and d.status = :status", Long.class)
                    .setParameter("id", id).setParameter("status", DeliveryStatus.ENTREGADO).getSingleResult();
            guard.check(delivered > 0, "Registra la entrega al cliente antes de cerrar el pedido delivery");
        }
        Long paid = em.createQuery("select count(x) from OrderBill x where x.order.id = :id and x.status = :status", Long.class)
                .setParameter("id", id).setParameter("status", OrderBillStates.PAGADA).getSingleResult();
        Long pending = em.createQuery("select count(x) from OrderBill x where x.order.id = :id and x.status = :status", Long.class)
                .setParameter("id", id).setParameter("status", OrderBillStates.ABIERTA).getSingleResult();
        guard.check(paid > 0 && pending == 0, "Se requiere una cuenta pagada para cerrar el pedido");
        order.changeStatus(OrderStatus.CERRADO);
        releaseTable(order);
        return view(order);
    }

    @Override @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void cancel(Long b, Long br, Long id, OrdersCancelRequest r) {
        guard.write(b, br, "PEDIDOS");
        CustomerOrder order = localOrder(b, br, id);
        em.lock(order, LockModeType.PESSIMISTIC_WRITE);
        boolean draft = order.getStatus() == OrderStatus.ABIERTO || order.getStatus() == OrderStatus.SOLICITADO;
        boolean sent = order.getStatus() == OrderStatus.CONFIRMADO || order.getStatus() == OrderStatus.PREPARANDO
                || order.getStatus() == OrderStatus.LISTO || order.getStatus() == OrderStatus.ENTREGADO;
        guard.check(draft || sent, "Este pedido ya no se puede anular");
        String reason = r == null || r.reason() == null || r.reason().isBlank() ? null : r.reason().trim();
        if (reason != null && reason.length() > 200) reason = reason.substring(0, 200);
        if (sent) {
            // Ya se envió a cocina: la anulación la autoriza el administrador y debe tener motivo.
            guard.write(b, br, "CONFIGURAR");
            guard.check(reason != null, "Indica el motivo de la anulación");
        }
        cancelUnpaidBill(order, "El pedido ya tiene cobros registrados; no se puede anular");
        List<OrderItem> lines = items.findByBusinessIdAndBranchIdAndOrderIdOrderByIdAsc(b, br, id);
        // Lo que la cocina no empezó vuelve al inventario; lo ya preparado queda como merma.
        List<Long> notStarted = lines.stream().filter(l -> l.getStatus() == OrderItemStatus.CONFIRMADO).map(OrderItem::getId).toList();
        long wasted = lines.stream().filter(l -> l.getStatus() == OrderItemStatus.PREPARANDO
                || l.getStatus() == OrderItemStatus.LISTO || l.getStatus() == OrderItemStatus.ENTREGADO).count();
        if (sent) inventoryOperations.returnOrderItems(order, notStarted, reason);
        for (OrderItem line : lines) {
            line.changeStatus(OrderItemStatus.ANULADO);
        }
        em.createQuery("select d from Delivery d where d.order.id = :id and d.status <> :done", Delivery.class)
                .setParameter("id", id).setParameter("done", DeliveryStatus.ENTREGADO).getResultList()
                .forEach(d -> d.changeStatus(DeliveryStatus.FALLIDO));
        String note = reason == null ? "Anulación del pedido" : reason;
        if (wasted > 0) note += " (merma: " + wasted + (wasted == 1 ? " plato ya preparado)" : " platos ya preparados)");
        order.changeChangeReason(note);
        order.changeStatus(OrderStatus.ANULADO);
        order.changeAmounts(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        releaseTable(order);
    }

    @Override
    public List<OrdersItemView> items(Long b, Long br, Long orderId) {
        guard.read(b, br);
        localOrder(b, br, orderId);
        return items.findByBusinessIdAndBranchIdAndOrderIdOrderByIdAsc(b, br, orderId)
                .stream().map(this::itemView).toList();
    }

    @Override
    public OrdersItemView item(Long b, Long br, Long id) {
        guard.read(b, br);
        return itemView(localItem(b, br, id));
    }

    @Override @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public OrdersItemView addItem(OrdersItemRequest r) {
        guard.check(r != null, "Solicitud obligatoria");
        guard.write(r.businessId(), r.branchId(), "PEDIDOS");
        CustomerOrder order = localOrder(r.businessId(), r.branchId(), r.orderId());
        openForItems(order);
        Product product = guard.require(Product.class, r.productId());
        guard.businessScope(product.getBusiness(), r.businessId());
        guard.check(product.isActive(), "El producto está inactivo");
        BranchProduct configured = branchProducts.findByBusinessIdAndBranchIdAndProductIdAndSalesChannel(
                        r.businessId(), r.branchId(), r.productId(), order.getSalesChannel())
                .orElseThrow(() -> new ResourceNotFoundException("BranchProduct", "productId", r.productId()));
        guard.check(configured.isVisible() && !configured.isBlocked(), "Producto no disponible para el canal seleccionado");
        guard.check(configured.getPreparationArea() != null,
                "Configura el área de preparación del producto en esta sucursal y canal");
        OrderItem line = new OrderItem(order.getBusiness(), order.getBranch(), order, product,
                product.getName(), r.quantity());
        line.changeUnitPrice(guard.money(configured.getPrice(), "precio"));
        line.changeSaleUnit(product.getSaleUnit());
        line.changePreparationNote(r.preparationNote());
        salesTax.assign(line);
        if (configured.getPreparationArea() != null) {
            guard.check(configured.getPreparationArea().isActive(), "Área de preparación inactiva");
            line.changePreparationArea(configured.getPreparationArea());
        }
        recipes.findFirstByBusinessIdAndProductIdAndActiveTrueOrderByVersionDesc(r.businessId(), r.productId())
                .ifPresent(line::changeRecipe);
        if (order.getWaiter() != null) line.changeOriginalWaiter(order.getWaiter());
        SalesTax.price(line, guard.amount(line.getQuantity(), line.getUnitPrice()));
        items.saveAndFlush(line);
        recalculate(order);
        return itemView(line);
    }

    @Override @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public OrdersItemView updateItem(Long b, Long br, Long id, OrdersItemUpdateRequest r) {
        guard.check(r != null, "Solicitud obligatoria");
        guard.write(b, br, "PEDIDOS");
        OrderItem line = localItem(b, br, id);
        openForItems(line.getOrder());
        em.refresh(line);
        guard.check(line.getStatus() == OrderItemStatus.PENDIENTE, "El detalle ya fue confirmado o anulado");
        line.changeQuantity(r.quantity());
        line.changePreparationNote(r.preparationNote());
        recalculateLine(line);
        recalculate(line.getOrder());
        return itemView(line);
    }

    @Override @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void cancelItem(Long b, Long br, Long id) {
        guard.write(b, br, "PEDIDOS");
        OrderItem line = localItem(b, br, id);
        openForItems(line.getOrder());
        em.refresh(line);
        guard.check(line.getStatus() == OrderItemStatus.PENDIENTE, "El detalle ya fue confirmado o anulado");
        line.changeStatus(OrderItemStatus.ANULADO);
        recalculate(line.getOrder());
    }

    @Override
    public List<OrdersModifierView> modifiers(Long b, Long br, Long itemId) {
        guard.read(b, br);
        localItem(b, br, itemId);
        return modifiers.findByOrderItemIdOrderByIdAsc(itemId).stream().map(this::modifierView).toList();
    }

    @Override @Transactional
    public OrdersModifierView addModifier(OrdersModifierRequest r) {
        guard.check(r != null, "Solicitud obligatoria");
        guard.write(r.businessId(), r.branchId(), "PEDIDOS");
        OrderItem line = localItem(r.businessId(), r.branchId(), r.orderItemId());
        editable(line.getOrder());
        guard.check(line.getStatus() == OrderItemStatus.PENDIENTE, "El detalle ya fue confirmado o anulado");
        Modifier modifier = guard.require(Modifier.class, r.modifierId());
        guard.businessScope(modifier.getBusiness(), r.businessId());
        guard.check(modifier.isActive(), "El modificador está inactivo");
        guard.check((modifier.getProduct() == null || Objects.equals(modifier.getProduct().getId(), line.getProduct().getId()))
                        && (modifier.getCategory() == null || (line.getProduct().getCategory() != null
                        && Objects.equals(modifier.getCategory().getId(), line.getProduct().getCategory().getId()))),
                "El modificador no corresponde al producto");
        guard.conflict(modifiers.findByOrderItemIdOrderByIdAsc(line.getId()).stream()
                        .anyMatch(m -> Objects.equals(m.getModifier().getId(), modifier.getId())),
                "El modificador ya está agregado al detalle");
        OrderItemModifier item = new OrderItemModifier(line.getBusiness(), line.getBranch(), line,
                modifier, modifier.getName(), r.quantity(), modifier.getExtraPrice());
        modifiers.saveAndFlush(item);
        recalculateLine(line);
        recalculate(line.getOrder());
        return modifierView(item);
    }

    @Override @Transactional
    public void removeModifier(Long b, Long br, Long id) {
        guard.write(b, br, "PEDIDOS");
        OrderItemModifier m = guard.local(OrderItemModifier.class, id, b, br,
                OrderItemModifier::getBusiness, OrderItemModifier::getBranch);
        OrderItem line = m.getOrderItem();
        editable(line.getOrder());
        guard.check(line.getStatus() == OrderItemStatus.PENDIENTE, "El detalle ya fue confirmado o anulado");
        modifiers.delete(m);
        modifiers.flush();
        recalculateLine(line);
        recalculate(line.getOrder());
    }

    @Override
    public OrdersRecipeSnapshotView snapshot(Long b, Long br, Long itemId) {
        guard.read(b, br);
        localItem(b, br, itemId);
        OrderItemRecipeSnapshot s = snapshots.findById(new OrderItemRecipeSnapshotId(b, br, itemId))
                .orElseThrow(() -> new ResourceNotFoundException("OrderItemRecipeSnapshot", "orderItemId", itemId));
        return new OrdersRecipeSnapshotView(itemId, s.getRecipeVersion(), s.getServings(),
                s.getYieldRatio(), s.getInstructionsSnapshot());
    }

    @Override
    public List<OrdersRecipeIngredientView> recipeIngredients(Long b, Long br, Long itemId) {
        guard.read(b, br);
        localItem(b, br, itemId);
        return snapshotIngredients.findByOrderItemId(itemId).stream()
                .map(i -> new OrdersRecipeIngredientView(itemId, i.getIngredient().getId(),
                        i.getIngredientNameSnapshot(), i.getBaseUnitSnapshot(), i.getBaseQuantityPerServing()))
                .toList();
    }

    private void applyOrderDetails(CustomerOrder order, Long customerId, Integer count,
                                   String name, String phone, String address, String notes) {
        if (customerId != null) {
            Customer customer = guard.require(Customer.class, customerId);
            guard.businessScope(customer.getBusiness(), order.getBusiness().getId());
            order.assignCustomer(customer);
        }
        if (count != null) {
            guard.check(count > 0, "La cantidad de comensales debe ser positiva");
            order.changeGuestCount(count);
        }
        order.changeContactName(name);
        order.changeContactPhone(phone);
        order.changeDeliveryAddress(address);
        order.changeNotes(notes);
        guard.check(order.getSalesChannel() != SalesChannel.DELIVERY
                        || (order.getDeliveryAddress() != null && order.getContactPhone() != null),
                "Delivery requiere dirección y teléfono");
    }

    private void phone(String value) {
        guard.check(value == null || value.isBlank()
                        || (value.matches("[0-9+() .-]+") && value.replaceAll("[^0-9]", "").matches("[0-9]{6,15}")),
                "El teléfono debe tener solo números, entre 6 y 15 dígitos");
    }

    private void editable(CustomerOrder order) {
        guard.check(order.getStatus() == OrderStatus.ABIERTO, "Solo pueden modificarse pedidos abiertos");
        assertNotBilled(order);
    }

    /**
     * Admite platos mientras el pedido siga en el local. Si alguien abrió «Cobrar» sin registrar pagos,
     * esa cuenta quedó corta: se anula y se vuelve a generar al cobrar.
     */
    private void openForItems(CustomerOrder order) {
        em.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        OrderStatus status = order.getStatus();
        boolean served = status == OrderStatus.ENTREGADO;
        guard.check(status == OrderStatus.ABIERTO || status == OrderStatus.CONFIRMADO || status == OrderStatus.PREPARANDO
                        || status == OrderStatus.LISTO || (served && order.getSalesChannel() == SalesChannel.MESA),
                served ? "El pedido ya se entregó. Abre uno nuevo para agregar platos" : "Este pedido ya no admite cambios");
        if (order.getSalesChannel() == SalesChannel.DELIVERY) {
            Long gone = em.createQuery("select count(d) from Delivery d where d.order.id = :id and d.status in :gone", Long.class)
                    .setParameter("id", order.getId())
                    .setParameter("gone", List.of(DeliveryStatus.EN_RUTA, DeliveryStatus.ENTREGADO)).getSingleResult();
            guard.conflict(gone > 0, "El envío ya salió. Abre un pedido nuevo para agregar platos");
        }
        cancelUnpaidBill(order, "El pedido ya tiene cobros registrados. Abre uno nuevo para agregar platos");
    }

    private void assertNotBilled(CustomerOrder order) {
        Long count = em.createQuery("select count(b) from OrderBill b where b.order.id = :id and b.status <> :status", Long.class)
                .setParameter("id", order.getId()).setParameter("status", OrderBillStates.ANULADA).getSingleResult();
        guard.conflict(count > 0, "No se puede modificar un pedido con una cuenta vigente");
    }

    /** Abrir «Cobrar» ya genera la cuenta: si el cliente se fue sin pagar, se anula junto con el pedido. */
    private void cancelUnpaidBill(CustomerOrder order, String paidMessage) {
        List<OrderBill> bills = em.createQuery("select b from OrderBill b where b.order.id = :id and b.status <> :status", OrderBill.class)
                .setParameter("id", order.getId()).setParameter("status", OrderBillStates.ANULADA)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
        for (OrderBill bill : bills) {
            Long applied = em.createQuery("select count(a) from PaymentApplication a where a.orderBill.id = :id and a.status = :status", Long.class)
                    .setParameter("id", bill.getId()).setParameter("status", PaymentApplicationStates.APLICADA).getSingleResult();
            guard.conflict(bill.getStatus() != OrderBillStates.ABIERTA || applied > 0,
                    paidMessage);
            bill.changeStatus(OrderBillStates.ANULADA);
        }
    }

    private String nextNumber(Long b, Long br) {
        int last = orders.findNumbers(b, br).stream().filter(n -> n.matches("[0-9]{1,9}"))
                .mapToInt(Integer::parseInt).max().orElse(0);
        return String.format("%04d", last + 1);
    }

    private void recalculateLine(OrderItem line) {
        BigDecimal total = guard.amount(line.getQuantity(), line.getUnitPrice());
        for (OrderItemModifier modifier : modifiers.findByOrderItemIdOrderByIdAsc(line.getId())) {
            total = total.add(guard.amount(line.getQuantity().multiply(modifier.getQuantity()), modifier.getUnitExtraPrice()));
        }
        SalesTax.price(line, total);
    }

    private void recalculate(CustomerOrder order) {
        BigDecimal fee = em.createQuery("select d.deliveryFeeSnapshot from Delivery d where d.order.id = :id", BigDecimal.class)
                .setParameter("id", order.getId()).getResultStream().findFirst().orElse(order.getDeliveryFee());
        SalesTax.refresh(em, order, fee);
    }

    private void releaseTable(CustomerOrder order) {
        if (order.getDiningTable() != null) {
            DiningTable t = em.find(DiningTable.class, order.getDiningTable().getId(), LockModeType.PESSIMISTIC_WRITE);
            if (t != null && t.getStatus() == DiningTableStatus.OCUPADA) t.changeStatus(DiningTableStatus.DISPONIBLE);
        }
    }

    private CustomerOrder localOrder(Long b, Long br, Long id) {
        return guard.local(CustomerOrder.class, id, b, br, CustomerOrder::getBusiness, CustomerOrder::getBranch);
    }

    private OrderItem localItem(Long b, Long br, Long id) {
        return guard.local(OrderItem.class, id, b, br, OrderItem::getBusiness, OrderItem::getBranch);
    }

    private OrdersView view(CustomerOrder o) {
        return new OrdersView(o.getId(), o.getBusiness().getId(), o.getBranch().getId(), o.getNumber(),
                o.getSalesChannel(), o.getStatus(), o.getCustomer() == null ? null : o.getCustomer().getId(),
                o.getDiningTable() == null ? null : o.getDiningTable().getId(), o.getGuestCount(),
                o.getSubtotal(), o.getDiscount(), o.getTax(), o.getDeliveryFee(), o.getTotal(), o.getNotes(),
                o.getRecordDate(), o.getCreatedAt(), o.getDeliveryAddress(), o.getContactPhone(), o.getContactName());
    }

    private OrdersItemView itemView(OrderItem i) {
        return new OrdersItemView(i.getId(), i.getOrder().getId(), i.getProduct().getId(),
                i.getPreparationArea() == null ? null : i.getPreparationArea().getId(),
                i.getDescription(), i.getQuantity(), i.getUnitPrice(), i.getSubtotal(), i.getTax(),
                i.getTotal(), i.getStatus(), i.getConfirmedAt(), i.getPreparationNote());
    }

    private OrdersModifierView modifierView(OrderItemModifier m) {
        return new OrdersModifierView(m.getId(), m.getOrderItem().getId(), m.getModifier().getId(),
                m.getModifierNameSnapshot(), m.getQuantity(), m.getUnitExtraPrice());
    }
}
