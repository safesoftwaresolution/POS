package com.sciencebot.pos.businesses.internal.services;

import com.sciencebot.pos.businesses.internal.entities.BusinessEntity;
import com.sciencebot.pos.businesses.internal.repositories.BusinessRepository;
import com.sciencebot.pos.stores.PlanStoreResolver;
import com.sciencebot.pos.stores.StoreFacade;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
class BranchPlanStoreResolver implements PlanStoreResolver {

    private final BusinessRepository businesses;
    /** Deferred: the stores services use this resolver themselves. */
    private final ObjectProvider<StoreFacade> stores;

    BranchPlanStoreResolver(BusinessRepository businesses, ObjectProvider<StoreFacade> stores) {
        this.businesses = businesses;
        this.stores = stores;
    }

    @Override
    public Long planStoreId(Long storeId) {
        if (storeId == null) {
            return null;
        }
        Long businessId = stores.getObject().getBusinessId(storeId);
        return businessId == null ? storeId
                : businesses.findById(businessId).map(BusinessEntity::getMainStoreId).orElse(storeId);
    }
}
