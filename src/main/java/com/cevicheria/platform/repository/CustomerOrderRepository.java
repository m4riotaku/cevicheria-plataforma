package com.cevicheria.platform.repository;

import com.cevicheria.platform.model.CustomerOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long> {
    List<CustomerOrder> findByBusinessIdAndBranchIdOrderByIdDesc(Long businessId, Long branchId);
    boolean existsByBusinessIdAndBranchIdAndNumber(Long businessId, Long branchId, String number);
    @org.springframework.data.jpa.repository.Query("select o.number from CustomerOrder o where o.business.id = :b and o.branch.id = :br")
    List<String> findNumbers(@org.springframework.data.repository.query.Param("b") Long businessId,
                             @org.springframework.data.repository.query.Param("br") Long branchId);
    boolean existsByBusinessIdAndRequestKey(Long businessId, String requestKey);
}
