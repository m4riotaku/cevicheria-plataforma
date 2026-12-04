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

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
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

    private static final Pattern BODY_BUSINESS_ID = Pattern.compile("\"businessId\"\\s*:\\s*\"?(\\d+)");
    private static final Pattern BODY_BUSINESS_REF = Pattern.compile("\"business\"\\s*:\\s*\\{\\s*\"id\"\\s*:\\s*\"?(\\d+)");
    private static final Pattern BODY_BRANCH_ID = Pattern.compile("\"branchId\"\\s*:\\s*\"?(\\d+)");
    private static final Pattern BODY_BRANCH_REF = Pattern.compile("\"branch\"\\s*:\\s*\\{\\s*\"id\"\\s*:\\s*\"?(\\d+)");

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
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Rule rule = RULES.stream().filter(r -> r.path().matcher(path).matches()).findFirst().orElse(null);
        if (rule == null) return true;

        boolean write = !("GET".equals(method) || "HEAD".equals(method));
        if (write && LEDGER.stream().anyMatch(l -> l.matcher(path).matches())
                && !("PUT".equals(method) && BATCH_EDIT.matcher(path).matches()))
            throw new ForbiddenOperationException("El inventario solo cambia con compras, ventas, anulaciones o mermas registradas; "
                    + "no se editan saldos, movimientos ni lotes directamente");
        boolean superAdmin = access.isSuperAdmin();
        Set<Long> businesses = new LinkedHashSet<>();

        addNumber(businesses, request.getParameter("businessId"));
        String branchParam = request.getParameter("branchId");
        if (branchParam != null) addOwner(businesses, Branch.class, branchParam);

        @SuppressWarnings("unchecked")
        Map<String, String> vars = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (vars != null)
        {
            for (Map.Entry<String, String> var : vars.entrySet())
            {
                String name = var.getKey();
                String value = var.getValue();
                if ("businessId".equals(name)) addNumber(businesses, value);
                else if ("id".equals(name) && rule.entity() != null) addOwner(businesses, rule.entity(), value);
                else if ("targetId".equals(name))
                    addOwner(businesses, path.contains("/brands/") ? SupplierBrand.class : SupplierCategory.class, value);
                else if (PATH_ENTITIES.containsKey(name)) addOwner(businesses, PATH_ENTITIES.get(name), value);
            }
        }

        Object body = request.getAttribute(CachedBodyFilter.BODY_ATTRIBUTE);
        // Crear nunca lleva id: con él, save() sobrescribiría un registro existente (incluso de otro negocio).
        if ("POST".equals(method) && body instanceof String raw && hasTopLevelKey(raw, "id"))
            throw new BadRequestException("Para crear un registro no se envía id");
        if (body instanceof String json && !json.isBlank())
        {
            addAll(businesses, BODY_BUSINESS_ID.matcher(json));
            addAll(businesses, BODY_BUSINESS_REF.matcher(json));
            Matcher branches = BODY_BRANCH_ID.matcher(json);
            while (branches.find()) addOwner(businesses, Branch.class, branches.group(1));
            Matcher branchRefs = BODY_BRANCH_REF.matcher(json);
            while (branchRefs.find()) addOwner(businesses, Branch.class, branchRefs.group(1));
        }

        if (businesses.size() > 1)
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

        if (businesses.isEmpty())
        {
            if (rule.platform() && superAdmin) return true;
            throw new BadRequestException("Indica el negocio de la operación");
        }

        Long businessId = businesses.iterator().next();
        if (rule.platform() && superAdmin) return true;
        String[] required = write ? rule.write() : rule.read();
        boolean allowed = required == null ? access.isMember(businessId) : access.hasAnyPermission(businessId, required);
        if (!allowed) throw new ForbiddenOperationException("No tienes permisos para esta operación");
        return true;
    }

    private static void addNumber(Set<Long> target, String value)
    {
        Long id = parse(value);
        if (id != null) target.add(id);
    }

    private static void addAll(Set<Long> target, Matcher matcher)
    {
        while (matcher.find()) addNumber(target, matcher.group(1));
    }

    /** Agrega el negocio dueño del registro. Si el registro no existe, el controlador responderá 404. */
    private void addOwner(Set<Long> target, Class<?> entity, String value)
    {
        Long id = parse(value);
        if (id == null) return;
        Object found = em.find(entity, id);
        if (found == null) return;
        if (found instanceof Business business)
        {
            target.add(business.getId());
            return;
        }
        try
        {
            Method getter = entity.getMethod("getBusiness");
            Object owner = getter.invoke(found);
            if (owner instanceof Business ownerBusiness) target.add(ownerBusiness.getId());
        }
        catch (ReflectiveOperationException ignored)
        {
            // Entidad sin negocio propio: no aporta información de alcance.
        }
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

    /** Busca una clave en el primer nivel de un objeto JSON (ignora objetos anidados y textos). */
    static boolean hasTopLevelKey(String json, String key)
    {
        int depth = 0;
        boolean inString = false, escaped = false;
        StringBuilder token = null;
        for (int i = 0; i < json.length(); i++)
        {
            char c = json.charAt(i);
            if (inString)
            {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"')
                {
                    inString = false;
                    if (depth == 1 && token != null)
                    {
                        int j = i + 1;
                        while (j < json.length() && Character.isWhitespace(json.charAt(j))) j++;
                        if (j < json.length() && json.charAt(j) == ':' && key.equals(token.toString())) return true;
                    }
                    token = null;
                }
                else if (token != null) token.append(c);
                continue;
            }
            if (c == '"') { inString = true; token = new StringBuilder(); }
            else if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') depth--;
        }
        return false;
    }
}
