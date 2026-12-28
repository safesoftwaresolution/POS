package com.sciencebot.pos.customers;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;

public interface CustomerFacade {
    Optional<CustomerDto> getById(Long id);
    Optional<CustomerDto> getByIdentification(String identification);
    CustomerDto createCustomer(CreateCustomerCommand command);
    /**
     * The store's customer with that identification, creating it if missing. Safe when several requests ask at once
     * (the first sales of a new store): the insert commits on its own and the losers read the winner's row.
     */
    CustomerDto getOrCreateCustomer(CreateCustomerCommand command);
    CustomerDto updateCustomer(Long id, UpdateCustomerCommand command);
    void deleteCustomer(Long id);
    Page<CustomerDto> searchCustomers(String search, Pageable pageable);

    /**
     * Locks this customer's row until the current transaction ends, so that records created lazily per customer
     * are created once. Unknown ids and other stores' customers are ignored.
     */
    void lock(Long customerId);
}
