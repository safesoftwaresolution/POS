package com.sciencebot.pos.products.internal.services;

import com.sciencebot.pos.products.internal.entities.ProductPin;
import com.sciencebot.pos.products.internal.repositories.ProductPinRepository;
import com.sciencebot.pos.users.UserDto;
import com.sciencebot.pos.users.UserFacade;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;

/** The pins of the signed-in user. The caller checks that the product belongs to the current store. */
@Service
@Transactional(readOnly = true)
public class ProductPinService {

    private final ProductPinRepository repository;
    private final UserFacade userFacade;

    public ProductPinService(ProductPinRepository repository, @Lazy UserFacade userFacade) {
        this.repository = repository;
        this.userFacade = userFacade;
    }

    /** Empty when nobody is signed in. */
    public Set<Long> pinnedProductIds() {
        return currentUserId().map(repository::findProductIdsByUserId).orElseGet(Set::of);
    }

    /** Idempotent: pinning twice or removing a pin that is not there changes nothing. */
    @Transactional
    public void setPinned(Long productId, boolean pinned) {
        Long userId = currentUserId()
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));
        if (!pinned) {
            repository.deleteByUserIdAndProductId(userId, productId);
        } else if (!repository.existsByUserIdAndProductId(userId, productId)) {
            repository.save(new ProductPin(userId, productId));
        }
    }

    private Optional<Long> currentUserId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) {
            return Optional.empty();
        }
        return userFacade.findByUsername(auth.getName()).map(UserDto::id);
    }
}
