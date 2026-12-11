package com.cevicheria.platform.security;

import com.cevicheria.platform.handlerException.BadRequestException;
import com.cevicheria.platform.handlerException.ForbiddenOperationException;
import com.cevicheria.platform.model.*;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.UrlPathHelper;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Aislamiento entre negocios para los módulos de catálogo, configuración, inventario, proveedores y clientes.
 *
 * <p>Los módulos de pedidos, cobros y personal ya validan permisos dentro de sus servicios. Este guardián cubre
 * el resto: identifica el negocio de la solicitud (parámetro, ruta, cuerpo JSON o el propio registro indicado
 * por su id) y exige que el usuario pertenezca a ese negocio para leer y que tenga el permiso adecuado para
 * escribir. Si la solicitud mezcla negocios, o señala un registro de otro negocio, se rechaza.</p>
 *
 * <p>El superadministrador solo pasa en los recursos de plataforma (negocios, locales y configuración del
 * negocio): administra la plataforma pero no opera cevicherías ni ve sus datos.</p>
 */
@Component
public class TenantGuardInterceptor implements HandlerInterceptor
{
    private static final String[] MEMBER = null;
    private static final String[] CATALOG = {"CONFIGURAR"};
    private static final String[] STOCK = {"INVENTARIO", "CONFIGURAR"};
    private static final String[] SUPPLY = {"COMPRAR", "INVENTARIO", "CONFIGURAR"};
    private static final String[] CUSTOMERS = {"PEDIDOS", "COBRAR", "FACTURAR", "CONFIGURAR"};
    private static final String[] BOOKINGS = {"PEDIDOS", "MESAS", "CONFIGURAR"};

    private record Rule(Pattern path, Class<?> entity, String[] read, String[] write, boolean platform) {}

    private static Rule rule(String regex, Class<?> entity, String[] read, String[] write, boolean platform)
    {
        return new Rule(Pattern.compile(regex), entity, read, write, platform);
    }

    private static final List<Rule> RULES = List.of(
            rule("^/businesses(/(active|\\d+))?/?$", Business.class, MEMBER, CATALOG, true),
            rule("^/branches(/.*)?$", Branch.class, MEMBER, CATALOG, true),
            rule("^/business-configurations(/.*)?$", null, MEMBER, CATALOG, true),
            rule("^/sales-tax/business/?$", null, MEMBER, CATALOG, true),
            rule("^/branch-configurations(/.*)?$", null, MEMBER, CATALOG, false),
            rule("^/branch-opening-hours(/.*)?$", null, MEMBER, CATALOG, false),
            rule("^/branch-products(/.*)?$", BranchProduct.class, MEMBER, CATALOG, false),
            rule("^/categories(/.*)?$", Category.class, MEMBER, new String[]{"CONFIGURAR", "INVENTARIO"}, false),
            rule("^/products(/.*)?$", Product.class, MEMBER, CATALOG, false),
            rule("^/recipes(/.*)?$", Recipe.class, MEMBER, CATALOG, false),
            rule("^/recipe-ingredients(/.*)?$", RecipeIngredient.class, MEMBER, CATALOG, false),
            rule("^/combo-options(/.*)?$", ComboOption.class, MEMBER, CATALOG, false),
            rule("^/modifiers(/.*)?$", Modifier.class, MEMBER, CATALOG, false),
            rule("^/modifier-ingredients(/.*)?$", ModifierIngredient.class, MEMBER, CATALOG, false),
            rule("^/promotions(/.*)?$", Promotion.class, MEMBER, CATALOG, false),
            rule("^/warehouses(/.*)?$", Warehouse.class, MEMBER, STOCK, false),
            rule("^/ingredients(/.*)?$", Ingredient.class, MEMBER, SUPPLY, false),
            rule("^/ingredient-presentations(/.*)?$", IngredientPresentation.class, MEMBER, SUPPLY, false),
            rule("^/inventory-balances(/.*)?$", InventoryBalance.class, MEMBER, STOCK, false),
            rule("^/inventory-batches(/.*)?$", InventoryBatch.class, STOCK, STOCK, false),
            rule("^/inventory-movements(/.*)?$", InventoryMovement.class, STOCK, STOCK, false),
            rule("^/inventory-operations(/.*)?$", InventoryOperation.class, STOCK, STOCK, false),
            rule("^/inventory-operation-details(/.*)?$", null, STOCK, STOCK, false),
            rule("^/inventory-waste(/.*)?$", null, STOCK, STOCK, false),
            rule("^/inventory-receipts(/.*)?$", null, SUPPLY, SUPPLY, false),
            rule("^/batch-controls(/.*)?$", BatchControl.class, STOCK, STOCK, false),
            rule("^/order-consumptions(/.*)?$", OrderConsumption.class, STOCK, STOCK, false),
            rule("^/supplier-brands(/.*)?$", SupplierBrand.class, SUPPLY, SUPPLY, false),
            rule("^/supplier-categories(/.*)?$", SupplierCategory.class, SUPPLY, SUPPLY, false),
            rule("^/suppliers(/.*)?$", Supplier.class, SUPPLY, SUPPLY, false),
            rule("^/supplier-ingredients(/.*)?$", SupplierIngredient.class, SUPPLY, SUPPLY, false),
            rule("^/supply-schedules(/.*)?$", SupplySchedule.class, SUPPLY, SUPPLY, false),
            rule("^/purchases(/.*)?$", Purchase.class, SUPPLY, SUPPLY, false),
            rule("^/purchase-items(/.*)?$", PurchaseItem.class, SUPPLY, SUPPLY, false),
            rule("^/purchase-orders(/.*)?$", PurchaseOrder.class, SUPPLY, SUPPLY, false),
            rule("^/purchase-order-items(/.*)?$", PurchaseOrderItem.class, SUPPLY, SUPPLY, false),
            rule("^/purchase-installments(/.*)?$", PurchaseInstallment.class, SUPPLY, SUPPLY, false),
            rule("^/delivery-zones(/.*)?$", DeliveryZone.class, MEMBER, CATALOG, false),
            rule("^/deliveries(/.*)?$", Delivery.class, CUSTOMERS, CUSTOMERS, false),
            rule("^/customers(/.*)?$", Customer.class, CUSTOMERS, CUSTOMERS, false),
            rule("^/customer/address(/.*)?$", CustomerAddress.class, CUSTOMERS, CUSTOMERS, false),
            rule("^/reservations(/.*)?$", Reservation.class, BOOKINGS, BOOKINGS, false)
    );

    /** Variables de ruta que señalan un registro de un negocio. */
    // Referencias en el cuerpo con forma {"x": {"id": n}}: su dueño también tiene que ser el negocio autorizado.
    private static final Map<String, Class<?>> BODY_ENTITIES = Map.ofEntries(
            Map.entry("category", Category.class),
            Map.entry("product", Product.class),
            Map.entry("comboProduct", Product.class),
            Map.entry("optionProduct", Product.class),
            Map.entry("ingredient", Ingredient.class),
            Map.entry("directIngredient", Ingredient.class),
            Map.entry("modifier", Modifier.class),
            Map.entry("recipe", Recipe.class),
            Map.entry("promotion", Promotion.class),
            Map.entry("supplier", Supplier.class),
            Map.entry("warehouse", Warehouse.class),
            Map.entry("preparationArea", PreparationArea.class),
            Map.entry("batch", InventoryBatch.class),
            Map.entry("customer", Customer.class)
    );

    private static final Map<String, Class<?>> PATH_ENTITIES = Map.ofEntries(
            Map.entry("branchId", Branch.class),
            Map.entry("batchId", InventoryBatch.class),
            Map.entry("categoryId", Category.class),
            Map.entry("productId", Product.class),
            Map.entry("comboProductId", Product.class),
            Map.entry("optionProductId", Product.class),
            Map.entry("ingredientId", Ingredient.class),
            Map.entry("modifierId", Modifier.class),
            Map.entry("operationId", InventoryOperation.class),
            Map.entry("orderItemId", OrderItem.class),
            Map.entry("promotionId", Promotion.class),
            Map.entry("recipeId", Recipe.class),
            Map.entry("reservationId", Reservation.class),
            Map.entry("supplierId", Supplier.class),
            Map.entry("warehouseId", Warehouse.class)
    );


    // Kardex: saldos, lotes, movimientos, operaciones y consumos son el resultado de compras,
    // ventas, anulaciones y mermas. Escribirlos directo descuadraría el inventario sin dejar rastro.
    private static final List<Pattern> LEDGER = List.of(
            Pattern.compile("^/inventory-balances(/.*)?$"),
            Pattern.compile("^/inventory-batches(/.*)?$"),
            Pattern.compile("^/inventory-movements(/.*)?$"),
            Pattern.compile("^/inventory-operations(/.*)?$"),
            Pattern.compile("^/inventory-operation-details(/.*)?$"),
            Pattern.compile("^/order-consumptions(/.*)?$"));
    // En un lote solo se corrige el vencimiento o se bloquea/desbloquea (la cantidad no).
    private static final Pattern BATCH_EDIT = Pattern.compile("^/inventory-batches/\\d+$");
    // Del saldo solo se fija el stock mínimo (alerta de reposición); la cantidad y el costo no.
    private static final Pattern MINIMUM_EDIT = Pattern.compile("^/inventory-balances/\\d+/minimum$");

    private final UsersAccessService access;
    private final EntityManager em;
    private final TransactionTemplate readOnly;

    public TenantGuardInterceptor(UsersAccessService access, EntityManager em, PlatformTransactionManager transactions)
    {
        this.access = access;
        this.em = em;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
    {
        if (!(handler instanceof HandlerMethod)) return true;
        // Las verificaciones navegan relaciones perezosas (membresía -> negocio, empleado, cuenta):
        // necesitan una sesión de Hibernate abierta, por eso corren dentro de una transacción de lectura.
        Boolean allowed = readOnly.execute(status -> enforce(request));
        return Boolean.TRUE.equals(allowed);
    }

    private boolean enforce(HttpServletRequest request)
    {
        String method = request.getMethod();
        if ("OPTIONS".equals(method)) return true;
        // Ruta decodificada, tal como la resuelve Spring MVC: "/%63ustomers" es "/customers".
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(request);
        if (path.contains("%") || path.contains(";"))
            throw new BadRequestException("Ruta no válida");
        Rule rule = RULES.stream().filter(r -> r.path().matcher(path).matches()).findFirst().orElse(null);
        if (rule == null) return true;

        boolean write = !("GET".equals(method) || "HEAD".equals(method));
        if (write && LEDGER.stream().anyMatch(l -> l.matcher(path).matches())
                && !("PUT".equals(method) && (BATCH_EDIT.matcher(path).matches() || MINIMUM_EDIT.matcher(path).matches())))
            throw new ForbiddenOperationException("El inventario solo cambia con compras, ventas, anulaciones o mermas registradas; "
                    + "no se editan saldos, movimientos ni lotes directamente");
        boolean superAdmin = access.isSuperAdmin();
        Scope scope = new Scope();

        scope.business(parse(request.getParameter("businessId")));
        String branchParam = request.getParameter("branchId");
        if (branchParam != null) scope.owner(Branch.class, parse(branchParam));

        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars != null)
        {
            for (Map.Entry<String, String> var : vars.entrySet())
            {
                String name = var.getKey();
                Long value = parse(var.getValue());
                if ("businessId".equals(name)) scope.business(value);
                else if ("id".equals(name) && rule.entity() != null) scope.owner(rule.entity(), value);
                else if ("targetId".equals(name))
                    scope.owner(path.contains("/brands/") ? SupplierBrand.class : SupplierCategory.class, value);
                else if (PATH_ENTITIES.containsKey(name)) scope.owner(PATH_ENTITIES.get(name), value);
            }
        }

        Object body = request.getAttribute(CachedBodyFilter.BODY_ATTRIBUTE);
        if (body instanceof String json && !json.isBlank())
        {
            Object tree;
            try
            {
                tree = JsonTree.parse(json);
            }
            catch (JsonTree.Invalid ex)
            {
                throw new BadRequestException("El cuerpo de la solicitud no es un JSON válido");
            }
            // Crear nunca lleva id escalar: save() lo trataría como actualización de un registro existente.
            if ("POST".equals(method) && tree instanceof Map<?, ?> root && root.containsKey("id")
                    && !(root.get("id") instanceof Map))
                throw new BadRequestException("Para crear un registro no se envía id");
            collect(tree, scope);
        }

        if (scope.businesses.size() > 1)
            throw new ForbiddenOperationException("La operación mezcla datos de negocios distintos");

        // Crear o eliminar un negocio es una operación de la plataforma.
        if (path.matches("^/businesses/?$") && "POST".equals(method)
                || path.matches("^/businesses/\\d+/?$") && "DELETE".equals(method))
        {
            if (superAdmin) return true;
            throw new ForbiddenOperationException("Solo la plataforma puede crear o eliminar negocios");
        }
        // El listado de negocios lo filtra el controlador según las membresías del usuario.
        if (!write && path.matches("^/businesses(/active)?/?$")) return true;

        if (scope.businesses.isEmpty())
        {
            if (rule.platform() && superAdmin) return true;
            throw new BadRequestException("Indica el negocio de la operación");
        }

        Long businessId = scope.businesses.iterator().next();
        if (rule.platform() && superAdmin) return true;
        String[] required = write ? rule.write() : rule.read();
        boolean allowed;
        if (scope.branches.isEmpty())
        {
            allowed = required == null ? access.isMember(businessId) : access.hasAnyPermission(businessId, required);
        }
        else
        {
            // La operación es de un local concreto: el permiso tiene que ser de ese local.
            allowed = true;
            for (Long branchId : scope.branches)
            {
                boolean ok = required == null ? access.isBranchMember(businessId, branchId)
                        : access.hasAnyBranchPermission(businessId, branchId, required);
                if (!ok) { allowed = false; break; }
            }
        }
        if (!allowed) throw new ForbiddenOperationException("No tienes permisos para esta operación");
        return true;
    }

    /** Negocios y locales que toca la solicitud. */
    private final class Scope
    {
        final Set<Long> businesses = new LinkedHashSet<>();
        final Set<Long> branches = new LinkedHashSet<>();

        void business(Long id)
        {
            if (id != null) businesses.add(id);
        }

        /** Agrega el negocio (y el local, si lo tiene) dueño del registro. Si no existe, el controlador dará 404. */
        void owner(Class<?> entity, Long id)
        {
            if (id == null || entity == null) return;
            Object found = em.find(entity, id);
            if (found == null) return;
            if (found instanceof Business business)
            {
                businesses.add(business.getId());
                return;
            }
            if (found instanceof Branch branch)
            {
                branches.add(branch.getId());
                if (branch.getBusiness() != null) businesses.add(branch.getBusiness().getId());
                return;
            }
            Object owner = call(found, "getBusiness");
            if (owner instanceof Business ownerBusiness) businesses.add(ownerBusiness.getId());
            Object branchOwner = call(found, "getBranch");
            if (branchOwner instanceof Branch b && b.getId() != null)
            {
                branches.add(b.getId());
                if (b.getBusiness() != null) businesses.add(b.getBusiness().getId());
            }
        }
    }

    private static Object call(Object target, String getter)
    {
        try
        {
            Method m = target.getClass().getMethod(getter);
            return m.invoke(target);
        }
        catch (ReflectiveOperationException ex)
        {
            return null;
        }
    }

    /** Recorre todo el cuerpo: negocio, local y cualquier referencia a registros con dueño, a cualquier profundidad. */
    private void collect(Object node, Scope scope)
    {
        if (node instanceof Map<?, ?> map)
        {
            for (Map.Entry<?, ?> e : map.entrySet())
            {
                String key = String.valueOf(e.getKey());
                Object v = e.getValue();
                if ("businessId".equals(key)) scope.business(number(v));
                else if ("business".equals(key) && v instanceof Map<?, ?> ref) scope.business(number(ref.get("id")));
                else if ("branchId".equals(key)) scope.owner(Branch.class, number(v));
                else if ("branch".equals(key) && v instanceof Map<?, ?> ref) scope.owner(Branch.class, number(ref.get("id")));
                else if (BODY_ENTITIES.containsKey(key) && v instanceof Map<?, ?> ref) scope.owner(BODY_ENTITIES.get(key), number(ref.get("id")));
                else if (PATH_ENTITIES.containsKey(key) && !(v instanceof Map) && !(v instanceof List)) scope.owner(PATH_ENTITIES.get(key), number(v));
                collect(v, scope);
            }
        }
        else if (node instanceof List<?> list)
        {
            for (Object item : list) collect(item, scope);
        }
    }

    private static Long number(Object v)
    {
        if (v instanceof java.math.BigDecimal n)
        {
            try { return n.longValueExact(); } catch (ArithmeticException ex) { return null; }
        }
        if (v instanceof String text) return parse(text);
        return null;
    }

    private static void addNumber(Set<Long> target, String value)
    {
        Long id = parse(value);
        if (id != null) target.add(id);
    }

    private static Long parse(String value)
    {
        if (value == null) return null;
        try
        {
            return Long.valueOf(value.trim());
        }
        catch (NumberFormatException ex)
        {
            return null;
        }
    }
}
