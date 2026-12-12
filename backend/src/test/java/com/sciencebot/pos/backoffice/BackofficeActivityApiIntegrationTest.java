package com.sciencebot.pos.backoffice;

import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreFacade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SUPER_ADMIN reading who sold and who did what on a chosen day, across stores. */
@SpringBootTest
@Transactional
class BackofficeActivityApiIntegrationTest {

    private static final String URL = "/api/v1/backoffice/activity";
    private static final String DAY = "2020-03-10";

    @Autowired private StoreFacade storeFacade;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private WebApplicationContext context;

    private MockMvc mockMvc;
    private long north;
    private long south;
    private long ana;
    private long bob;
    private long carla;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        north = store("Norte", "norte@activity.test");
        south = store("Sur", "sur@activity.test");
        ana = user("ana.act", "Ana Perez", north);
        bob = user("bob.act~del99", "Bob Diaz", north);
        carla = user("carla.act", "Carla Ruiz", south);

        long first = sale(north, ana, "F-1", "1000", at("2020-03-10T00:00:00"));
        sale(north, ana, "F-2", "500", at("2020-03-10T12:00:00"));
        sale(north, bob, "F-3", "200", at("2020-03-10T23:59:59"));
        sale(south, carla, "F-4", "5000", at("2020-03-10T09:00:00"));
        // Outside the day, on both sides.
        sale(north, ana, "F-0", "9999", at("2020-03-09T23:59:59"));
        sale(north, ana, "F-5", "9999", at("2020-03-11T00:00:00"));

        saleItem(first, "Camisa", 2);
        insert("UPDATE sale_items SET presentation_name = 'Paquete x3' WHERE sale_id = ?", first);
        insert("INSERT INTO sale_returns (sale_id, store_id, user_id, reason, total_refund, cash_refund, created_at) "
                + "VALUES (?, ?, ?, 'Talla', 300, 300, ?)", first, north, ana, at("2020-03-10T13:00:00"));
    }

    private static Timestamp at(String dateTime) {
        return Timestamp.valueOf(LocalDateTime.parse(dateTime));
    }

    private void insert(String sql, Object... args) {
        jdbc.update(sql, args);
    }

    private long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private long store(String name, String email) {
        return storeFacade.createStore(new CreateStoreCommand(name, null, null, email, null, null, null)).id();
    }

    private long user(String username, String fullName, long storeId) {
        Timestamp now = at("2020-01-01T00:00:00");
        insert("INSERT INTO users (username, password, full_name, role, active, email_verified, store_id, created_at, "
                + "updated_at) VALUES (?, 'x', ?, 'SELLER', TRUE, TRUE, ?, ?, ?)", username, fullName, storeId, now, now);
        return id("SELECT id FROM users WHERE username = ?", username);
    }

    private long sale(long storeId, long userId, String number, String total, Timestamp createdAt) {
        insert("INSERT INTO sales (store_id, invoice_number, customer_id, total_amount, discount_amount, cash_received, "
                + "cash_change, payment_method, user_id, created_at) VALUES (?, ?, 1, " + total + ", 0, " + total
                + ", 0, 'CASH', ?, ?)", storeId, number, userId, createdAt);
        return id("SELECT id FROM sales WHERE invoice_number = ?", number);
    }

    private void saleItem(long saleId, String name, int quantity) {
        insert("INSERT INTO sale_items (sale_id, product_id, item_type, item_name, quantity, units, unit_price, subtotal, "
                + "discount_amount, tax_rate, tax_amount) VALUES (?, 1, 'PRODUCT', ?, ?, ?, 500, 1000, 0, 0, 0)",
                saleId, name, quantity, quantity);
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void day_showsWhatEachStoreAndPersonSold() throws Exception {
        mockMvc.perform(get(URL).param("date", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value(DAY))
                .andExpect(jsonPath("$.salesCount").value(4))
                .andExpect(jsonPath("$.salesAmount").value(6700.0))
                .andExpect(jsonPath("$.refundsAmount").value(300.0))
                .andExpect(jsonPath("$.stores.length()").value(2))
                // Best seller first.
                .andExpect(jsonPath("$.stores[0].name").value("Sur"))
                .andExpect(jsonPath("$.stores[0].salesAmount").value(5000.0))
                .andExpect(jsonPath("$.stores[1].name").value("Norte"))
                .andExpect(jsonPath("$.stores[1].salesCount").value(3))
                .andExpect(jsonPath("$.stores[1].salesAmount").value(1700.0))
                .andExpect(jsonPath("$.stores[1].refundsAmount").value(300.0))
                .andExpect(jsonPath("$.stores[1].users.length()").value(2))
                .andExpect(jsonPath("$.stores[1].users[0].fullName").value("Ana Perez"))
                .andExpect(jsonPath("$.stores[1].users[0].salesCount").value(2))
                .andExpect(jsonPath("$.stores[1].users[0].salesAmount").value(1500.0))
                .andExpect(jsonPath("$.stores[1].users[0].actions").value(3))
                // A deleted user keeps the name they had.
                .andExpect(jsonPath("$.stores[1].users[1].username").value("bob.act"));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void day_withoutActivity_isEmpty() throws Exception {
        mockMvc.perform(get(URL).param("date", "2019-01-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salesCount").value(0))
                .andExpect(jsonPath("$.salesAmount").value(0))
                .andExpect(jsonPath("$.stores.length()").value(0));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void person_listsEverythingTheyDidInOrder() throws Exception {
        Timestamp now = at("2020-03-10T08:00:00");
        insert("INSERT INTO cash_sessions (store_id, user_id, status, opening_float, opened_at, last_activity_at, "
                + "closed_at, closed_by_user_id, counted_cash, difference) VALUES (?, ?, 'CLOSED', 100, ?, ?, ?, ?, 1400, -50)",
                north, ana, now, now, at("2020-03-10T20:00:00"), ana);
        long session = id("SELECT id FROM cash_sessions WHERE user_id = ?", ana);
        insert("INSERT INTO cash_movements (store_id, session_id, user_id, type, amount, reason, created_at) "
                + "VALUES (?, ?, ?, 'OUT', 40, 'Domicilio', ?)", north, session, ana, at("2020-03-10T14:00:00"));
        insert("INSERT INTO suppliers (store_id, company_name, tax_id, active, created_at, updated_at) "
                + "VALUES (?, 'Textiles SA', '900', TRUE, ?, ?)", north, now, now);
        long supplier = id("SELECT id FROM suppliers WHERE store_id = ?", north);
        insert("INSERT INTO purchases (store_id, supplier_id, invoice_number, total_amount, user_id, created_at) "
                + "VALUES (?, ?, 'C-7', 800, ?, ?)", north, supplier, ana, at("2020-03-10T15:00:00"));
        insert("INSERT INTO inventory_movements (store_id, product_id, movement_type, quantity, previous_stock, new_stock, "
                + "reason, user_id, created_at) VALUES (?, 1, 'SALIDA', 3, 10, 7, 'Averiado', ?, ?)",
                north, ana, at("2020-03-10T16:00:00"));
        // Stock moved by a sale is already told by the sale itself.
        insert("INSERT INTO inventory_movements (store_id, product_id, movement_type, quantity, previous_stock, new_stock, "
                + "reason, user_id, created_at) VALUES (?, 1, 'VENTA', 2, 12, 10, 'Venta', ?, ?)",
                north, ana, at("2020-03-10T00:00:00"));
        insert("INSERT INTO customers (store_id, full_name, identification, active, created_at, updated_at) "
                + "VALUES (?, 'Luis Mora', '123', TRUE, ?, ?)", north, now, now);
        long customer = id("SELECT id FROM customers WHERE store_id = ?", north);
        insert("INSERT INTO credit_accounts (store_id, customer_id, balance, created_at, updated_at) VALUES (?, ?, 0, ?, ?)",
                north, customer, now, now);
        long account = id("SELECT id FROM credit_accounts WHERE customer_id = ?", customer);
        insert("INSERT INTO credit_movements (store_id, account_id, customer_id, type, amount, balance_after, user_id, "
                + "created_at) VALUES (?, ?, ?, 'PAYMENT', 250, 0, ?, ?)",
                north, account, customer, ana, at("2020-03-10T17:00:00"));
        insert("INSERT INTO finance_movements (store_id, type, category, description, amount, payment_method, "
                + "movement_date, username, created_at, updated_at) VALUES (?, 'EXPENSE', 'Arriendo', 'Marzo', 90, 'CASH', "
                + "DATE '2020-03-01', ?, ?, ?)", north, "ana.act", at("2020-03-10T18:00:00"), at("2020-03-10T18:00:00"));

        mockMvc.perform(get(URL + "/stores/{store}/users/{user}", north, ana).param("date", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].type").value(org.hamcrest.Matchers.contains(
                        "SALE", "CASH_OPEN", "SALE", "RETURN", "CASH_OUT", "PURCHASE", "INVENTORY", "CREDIT_PAYMENT",
                        "EXPENSE", "CASH_CLOSE")))
                .andExpect(jsonPath("$[0].reference").value("F-1"))
                .andExpect(jsonPath("$[0].detail").value("2 x Camisa (Paquete x3)"))
                .andExpect(jsonPath("$[0].amount").value(1000.0))
                .andExpect(jsonPath("$[3].reference").value("F-1"))
                .andExpect(jsonPath("$[5].reference").value("Textiles SA"))
                .andExpect(jsonPath("$[6].detail").value("SALIDA 3: Averiado"))
                .andExpect(jsonPath("$[7].reference").value("Luis Mora"))
                .andExpect(jsonPath("$[9].amount").value(1400.0))
                .andExpect(jsonPath("$[9].difference").value(-50.0));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void financeMovement_belongsToWhoeverHadThatUsernameThen() throws Exception {
        long deleted = user("dana.tmp", "Dana Anterior", north);
        insert("UPDATE users SET username = ? WHERE id = ?", "dana.act~del" + deleted, deleted);
        long successor = user("dana.act", "Dana Nueva", north);
        insert("UPDATE users SET created_at = ? WHERE id = ?", at("2020-03-11T00:00:00"), successor);
        insert("INSERT INTO finance_movements (store_id, type, category, amount, payment_method, movement_date, "
                + "username, created_at, updated_at) VALUES (?, 'INCOME', 'Alquiler', 70, 'CASH', DATE '2020-03-10', "
                + "'dana.act', ?, ?)", north, at("2020-03-10T19:00:00"), at("2020-03-10T19:00:00"));

        mockMvc.perform(get(URL + "/stores/{store}/users/{user}", north, deleted).param("date", DAY))
                .andExpect(jsonPath("$[*].type").value(org.hamcrest.Matchers.contains("INCOME")));
        mockMvc.perform(get(URL + "/stores/{store}/users/{user}", north, successor).param("date", DAY))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void person_isScopedToTheStore() throws Exception {
        mockMvc.perform(get(URL + "/stores/{store}/users/{user}", south, ana).param("date", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @WithMockUser(roles = "SUPER_ADMIN")
    void malformedDate_isRefused() throws Exception {
        mockMvc.perform(get(URL).param("date", "10/03/2020")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMINISTRATOR", "SUPERVISOR", "SELLER"})
    void storeRoles_areRefused(String role) throws Exception {
        var user = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                .user("someone").roles(role);

        mockMvc.perform(get(URL).param("date", DAY).with(user)).andExpect(status().isForbidden());
        mockMvc.perform(get(URL + "/stores/{store}/users/{user}", north, ana).param("date", DAY).with(user))
                .andExpect(status().isForbidden());
    }
}
