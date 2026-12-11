package com.cevicheria.platform.security;

import com.cevicheria.platform.handlerException.ForbiddenOperationException;
import com.cevicheria.platform.handlerException.UnauthenticatedRequestException;
import com.cevicheria.platform.handlerException.ResourceNotFoundException;
import com.cevicheria.platform.model.UserBusiness;
import com.cevicheria.platform.model.enums.PlatformRole;
import com.cevicheria.platform.repository.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import java.util.Optional;

@Service
public class UsersAccessService
{
    private final UserBusinessRepository userBusinesses;
    private final UserRoleRepository userRoles;
    private final UserBusinessRoleRepository businessRoles;
    private final BranchRepository branches;
    private final UserAccountRepository accounts;

    public UsersAccessService(UserBusinessRepository members, UserRoleRepository roles, UserBusinessRoleRepository businessRoles, BranchRepository branches, UserAccountRepository accounts) {
        this.userBusinesses = members;
        this.userRoles = roles;
        this.businessRoles = businessRoles;
        this.branches = branches;
        this.accounts = accounts;
    }

    public Long currentUserId()
    {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof String value))
            throw new UnauthenticatedRequestException("Debes iniciar sesión");
        try
        {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new UnauthenticatedRequestException("Identidad inválida");
        }
    }

    public boolean isSuperAdmin()
    {
        return accounts.findById(currentUserId())
                .map(u -> u.isActive() && u.getPlatformRole() == PlatformRole.SUPERADMIN)
                .orElse(false);
    }

    public void requireSuperAdmin()
    {
        if (!isSuperAdmin()) forbidden();
    }

    /**
     * Dueño real del negocio. El superadministrador administra la plataforma pero no opera negocios
     * (pedidos, cobros, carta, inventario), por eso ya no pasa esta verificación.
     */
    public boolean isBusinessOwner(Long businessId)
    {
        if (businessId == null) return false;
        return membership(businessId)
                .map(m -> m.isActive() && m.isOwner()
                        && m.getBusiness().isActive()
                        && m.getUserAccount().isActive()
                        && (m.getEmployee() == null || m.getEmployee().isActive()))
                .orElse(false);
    }

    public void requireBusinessOwner(Long businessId)
    {
        if (!isBusinessOwner(businessId)) forbidden();
    }

    /** Dueño del negocio o superadministrador: solo para gestionar dueños y cuentas desde la plataforma. */
    public void requireOwnerOrPlatform(Long businessId)
    {
        if (isSuperAdmin()) return;
        requireBusinessOwner(businessId);
    }

    /** Pertenece al negocio con una membresía activa y algún rol activo (o es dueño). */
    public boolean isMember(Long businessId)
    {
        if (businessId == null) return false;
        if (isBusinessOwner(businessId)) return true;
        Optional<UserBusiness> member = membership(businessId).filter(m -> m.isActive()
                && m.getBusiness().isActive() && m.getUserAccount().isActive()
                && (m.getEmployee() == null || m.getEmployee().isActive()));
        if (member.isEmpty()) return false;
        Long id = member.get().getId();
        return businessRoles.hasAnyActivePermission(businessId, id)
                || userRoles.existsActiveInAnyBranch(businessId, id);
    }

    /** Tiene alguno de los permisos en el negocio (rol de negocio o rol en cualquiera de sus locales). */
    public boolean hasAnyPermission(Long businessId, String... permissions)
    {
        if (businessId == null) return false;
        if (isBusinessOwner(businessId)) return true;
        Optional<UserBusiness> member = membership(businessId).filter(UserBusiness::isActive);
        if (member.isEmpty()) return false;
        Long id = member.get().getId();
        for (String permission : permissions)
        {
            if (businessRoles.hasActivePermission(businessId, id, permission)) return true;
            if (userRoles.hasActivePermissionInAnyBranch(businessId, id, permission)) return true;
        }
        return false;
    }

    /** Tiene alguno de los permisos en ese local concreto (rol de negocio o rol asignado en el local). */
    public boolean hasAnyBranchPermission(Long businessId, Long branchId, String... permissions)
    {
        if (businessId == null || branchId == null) return false;
        if (!branches.existsByIdAndBusinessId(branchId, businessId)) return false;
        if (isBusinessOwner(businessId)) return true;
        if (!branches.existsByIdAndBusinessIdAndActiveTrue(branchId, businessId)) return false;
        Optional<UserBusiness> member = membership(businessId).filter(UserBusiness::isActive);
        if (member.isEmpty()) return false;
        Long id = member.get().getId();
        for (String permission : permissions)
        {
            if (businessRoles.hasActivePermission(businessId, id, permission)) return true;
            if (userRoles.hasActivePermission(businessId, branchId, id, permission)) return true;
        }
        return false;
    }

    /** Pertenece a ese local (rol de negocio con permisos o rol activo en el local). */
    public boolean isBranchMember(Long businessId, Long branchId)
    {
        if (businessId == null || branchId == null) return false;
        if (!branches.existsByIdAndBusinessId(branchId, businessId)) return false;
        if (isBusinessOwner(businessId)) return true;
        if (!branches.existsByIdAndBusinessIdAndActiveTrue(branchId, businessId)) return false;
        Optional<UserBusiness> member = membership(businessId).filter(UserBusiness::isActive);
        if (member.isEmpty()) return false;
        Long id = member.get().getId();
        return businessRoles.hasAnyActivePermission(businessId, id)
                || userRoles.existsByBusinessIdAndBranchIdAndUserBusinessIdAndActiveTrue(businessId, branchId, id);
    }

    public void requireBusinessPermission(Long businessId, String permission)
    {
        if (isBusinessOwner(businessId)) return;
        UserBusiness member = membership(businessId).filter(UserBusiness::isActive)
                .orElseThrow(this::forbiddenException);
        if (businessRoles.hasActivePermission(businessId, member.getId(), permission)) return;
        forbidden();
    }

    public void requireBranchPermission(Long businessId, Long branchId, String permission)
    {
        ensureBranch(businessId, branchId);

        if (isBusinessOwner(businessId)) return;

        if (!branches.existsByIdAndBusinessIdAndActiveTrue(branchId, businessId)) forbidden();

        UserBusiness member = membership(businessId).filter(UserBusiness::isActive)
                .orElseThrow(this::forbiddenException);

        if (businessRoles.hasActivePermission(businessId, member.getId(), permission)) return;

        if (userRoles.hasActivePermission(businessId, branchId, member.getId(), permission)) return;
        forbidden();
    }

    public void requireBranchRead(Long businessId, Long branchId)
    {
        ensureBranch(businessId, branchId);

        if (isBusinessOwner(businessId)) return;

        if (!branches.existsByIdAndBusinessIdAndActiveTrue(branchId, businessId)) forbidden();

        UserBusiness member = membership(businessId).filter(UserBusiness::isActive)
                .orElseThrow(this::forbiddenException);

        if (businessRoles.hasAnyActivePermission(businessId, member.getId())) return;

        if (userRoles.existsByBusinessIdAndBranchIdAndUserBusinessIdAndActiveTrue(businessId, branchId, member.getId())) return;

        forbidden();
    }

    public void requireBranchManage(Long businessId, Long branchId)
    {
        requireBranchPermission(businessId, branchId, "CONFIGURAR");
    }

    /** Empleado vinculado a la cuenta que inició sesión, o null si no tiene. */
    public Long currentEmployeeId(Long businessId)
    {
        return membership(businessId).filter(UserBusiness::isActive).map(UserBusiness::getEmployee)
                .map(com.cevicheria.platform.model.Employee::getId).orElse(null);
    }

    private Optional<UserBusiness> membership(Long businessId)
    {
        return userBusinesses.findByBusinessIdAndUserAccountId(businessId, currentUserId());
    }

    private void ensureBranch(Long businessId, Long branchId)
    {
        if (!branches.existsByIdAndBusinessId(branchId, businessId)) throw new ResourceNotFoundException("Branch", "ID", branchId);
    }

    private ForbiddenOperationException forbiddenException()
    {
        return new ForbiddenOperationException("No tienes permisos para esta operación");
    }

    private void forbidden()
    {
        throw forbiddenException();
    }
}