package com.restaurantsaas.restaurant_saas.menu;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    List<MenuItem> findByTenantId(Long tenantId);

    Optional<MenuItem> findByIdAndTenantId(Long id, Long tenantId);
}
