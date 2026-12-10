package com.sciencebot.pos.businesses.internal.services;

import com.sciencebot.pos.businesses.BranchDto;
import com.sciencebot.pos.businesses.BranchInventoryDto;
import com.sciencebot.pos.businesses.BusinessDto;
import com.sciencebot.pos.businesses.BusinessFacade;
import com.sciencebot.pos.businesses.internal.repositories.BusinessInventoryDao;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** The stock of every branch for the owner of a business. The branches never come from the request. */
@Service
@Transactional(readOnly = true)
public class BusinessInventoryService {

    static final int MAX_SIZE = 100;

    private final BusinessFacade businessFacade;
    private final BusinessInventoryDao dao;

    public BusinessInventoryService(BusinessFacade businessFacade, BusinessInventoryDao dao) {
        this.businessFacade = businessFacade;
        this.dao = dao;
    }

    /** {@code storeId} narrows the list to one branch, which must belong to the owner's business. */
    public BranchInventoryDto inventory(String ownerUsername, String query, Long storeId, int page, int size) {
        BusinessDto business = businessFacade.findByOwnerUsername(ownerUsername)
                .orElseThrow(() -> new AccessDeniedException("No eres dueño de un negocio."));
        Map<Long, String> names = business.branches().stream()
                .collect(Collectors.toMap(BranchDto::storeId, BranchDto::name));
        if (storeId != null && !names.containsKey(storeId)) {
            throw new AccessDeniedException("La sucursal no pertenece a tu negocio.");
        }
        List<Long> storeIds = storeId != null ? List.of(storeId) : List.copyOf(names.keySet());
        int safePage = Math.max(0, page);
        int safeSize = Math.clamp(size, 1, MAX_SIZE);
        String pattern = "%" + (query == null ? "" : query.trim().toLowerCase(Locale.ROOT)) + "%";
        return new BranchInventoryDto(dao.items(storeIds, names, pattern, (long) safePage * safeSize, safeSize),
                safePage, safeSize, dao.count(storeIds, pattern));
    }
}
