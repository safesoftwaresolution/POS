package com.sciencebot.pos.products;

import com.jayway.jsonpath.JsonPath;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.stores.CreateStoreCommand;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import com.sciencebot.pos.users.CreateUserCommand;
import com.sciencebot.pos.users.UserFacade;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * One day of a butcher shop, end to end through the REST API with real logins (weighed-products.md, phase P1): the
 * owner creates the products sold by weight, buys from the slaughterhouse, the cashier opens the till and sells by
 * the gram, a customer returns part of a cut, the owner writes off shrinkage, a sale is voided, the till is closed
 * and the reports are read. Every amount is checked against the rule grams × price per kilo ÷ 1000, in whole pesos.
 * Its own H2 database, so no other test's data or schema resets reach it.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:butcher_shop_e2e;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.jpa.show-sql=false"})
@SuppressWarnings("unchecked")
class ButcherShopEndToEndTest {

    private static final String PASSWORD = "Carniceria2026";
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    @Autowired private WebApplicationContext context;
    @Autowired private StoreFacade storeFacade;
    @Autowired private UserFacade userFacade;
    @Autowired private JdbcClient db;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        db.sql("create sequence if not exists invoice_seq start with 1").update();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void aButcherShopSellsByTheGramFromCreatingItsProductsToClosingTheTill() throws Exception {
        // --- The shop: an approved store, its owner and a cashier, who log in like the POS does.
        StoreDto store = storeFacade.createStore(new CreateStoreCommand("Carnicería La Res de Oro", null, null,
                "laresdeoro@carniceria.test", null, null, null));
        storeFacade.changeStatus(store.id(), "ACTIVE");
        userFacade.createUser(new CreateUserCommand("Don Aurelio", "aurelio", "aurelio@carniceria.test", PASSWORD,
                "ADMINISTRATOR", store.id()));
        userFacade.createUser(new CreateUserCommand("Marta Cajera", "marta", "marta@carniceria.test", PASSWORD,
                "SELLER", store.id()));
        TenantContext.clear();
        String owner = login("aurelio");
        String cashier = login("marta");

        // --- 1. The owner creates the cuts. Prices are per kilo, minimum stock in grams.
        long categoryId = categoryId(owner, "Alimentos y Abarrotes");
        long ground = createProduct(owner, "CAR-001", "Carne molida de res", categoryId, "18000", "28500", 2000, "101");
        long tenderloin = createProduct(owner, "CAR-002", "Lomo fino de res", categoryId, "32000", "48000", 8000, "102");
        long ribs = createProduct(owner, "CER-001", "Costilla de cerdo", categoryId, "14000", "22000", 3000, "201");
        long chorizo = createUnitProduct(owner, "EMB-001", "Chorizo santarrosano x5", categoryId, "9000", "13500", 5);

        String groundJson = expect(owner, get("/api/v1/products/" + ground), 200);
        assertThat((Boolean) JsonPath.read(groundJson, "$.soldByWeight")).isTrue();
        assertThat((String) JsonPath.read(groundJson, "$.scalePlu")).isEqualTo("101");
        assertThat((Integer) JsonPath.read(groundJson, "$.quantityAvailable")).isZero();

        // A scale code is unique in the store and only for products sold by weight.
        assertThat(message(expect(owner, post("/api/v1/products"), productJson("CAR-003", "Sobrebarriga", categoryId,
                "15000", "24000", 1000, 0, true, "101"), 400))).isEqualTo("Ya existe un producto con el código de balanza: 101");
        assertThat(message(expect(owner, post("/api/v1/products"), productJson("EMB-002", "Salchichón", categoryId,
                "5000", "8000", 5, 0, false, "301"), 400))).isEqualTo("El código de balanza solo aplica a productos por peso");

        // The cashier's POS catalog tells which products are weighed.
        String pos = expect(cashier, get("/api/v1/products/pos"), 200);
        assertThat((List<Boolean>) JsonPath.read(pos, "$[?(@.id == " + ground + ")].soldByWeight")).containsExactly(true);
        assertThat((List<Boolean>) JsonPath.read(pos, "$[?(@.id == " + chorizo + ")].soldByWeight")).containsExactly(false);

        // --- 2. Buying from the slaughterhouse: grams at a cost per kilo.
        long supplier = id(expect(owner, post("/api/v1/suppliers"), """
                {"companyName":"Frigorífico Guadalupe","taxId":"900123456-7","contactName":"Luis Pérez",
                 "email":"ventas@frigorifico.test","phone":"3001234567","address":"Bogotá"}""", 201));
        String purchaseKey = UUID.randomUUID().toString();
        String purchaseBody = """
                {"supplierId":%d,"invoiceNumber":"FG-1001","items":[
                  {"productId":%d,"quantity":25000,"unitCost":18000},
                  {"productId":%d,"quantity":8500,"unitCost":32000},
                  {"productId":%d,"quantity":12350,"unitCost":14000},
                  {"productId":%d,"quantity":20,"unitCost":9000}]}""".formatted(supplier, ground, tenderloin, ribs, chorizo);
        String purchase = expect(owner, post("/api/v1/purchases").header("Idempotency-Key", purchaseKey), purchaseBody, 201);
        // 25 kg × 18.000 + 8,5 kg × 32.000 + 12,35 kg × 14.000 + 20 × 9.000
        assertMoney(purchase, "$.totalAmount", "1074900");
        assertMoney(purchase, "$.items[?(@.productId == " + ribs + ")].subtotal", "172900");
        assertThat((List<Boolean>) JsonPath.read(purchase, "$.items[?(@.productId == " + ribs + ")].soldByWeight"))
                .containsExactly(true);
        // The same purchase sent twice (a retried request) enters the meat once.
        expect(owner, post("/api/v1/purchases").header("Idempotency-Key", purchaseKey), purchaseBody, 201);
        assertStock(owner, Map.of(ground, 25000, tenderloin, 8500, ribs, 12350, chorizo, 20));
        assertMoney(expect(owner, get("/api/v1/products/" + ground), 200), "$.purchasePrice", "18000");

        // --- 3. The cashier opens the till and sells by the gram.
        long till = id(expect(cashier, post("/api/v1/cash-sessions/open"), "{\"openingFloat\":100000}", 201));

        // 1,350 kg of ground beef at 28.500/kg = 38.475, plus 2 packs of chorizo at 13.500 = 27.000.
        String sale1 = sell(cashier, "70000", item(ground, 1350), item(chorizo, 2));
        assertMoney(sale1, "$.totalAmount", "65475");
        assertMoney(sale1, "$.cashChange", "4525");
        assertMoney(sale1, "$.items[?(@.productId == " + ground + ")].subtotal", "38475");
        assertMoney(sale1, "$.items[?(@.productId == " + ground + ")].unitPrice", "28500");
        assertThat((List<Integer>) JsonPath.read(sale1, "$.items[?(@.productId == " + ground + ")].quantity"))
                .containsExactly(1350);
        assertThat((List<Boolean>) JsonPath.read(sale1, "$.items[?(@.productId == " + chorizo + ")].soldByWeight"))
                .containsExactly(false);

        // 750 g of tenderloin = 36.000 and 2,480 kg of ribs = 54.560.
        String sale2 = sell(cashier, "100000", item(tenderloin, 750), item(ribs, 2480));
        assertMoney(sale2, "$.totalAmount", "90560");

        // Two weighings of the same product on one ticket: 500 g = 14.250 and 333 g = 9.490,5 → 9.491.
        String sale3 = sell(cashier, "25000", item(ground, 500), item(ground, 333));
        assertMoney(sale3, "$.totalAmount", "23741");

        // More tenderloin than there is, and weights outside 1 g – 100 kg, are refused and move nothing.
        assertThat(message(expect(cashier, post("/api/v1/sales"), saleJson("500000", item(tenderloin, 8000)), 400)))
                .isEqualTo("Stock insuficiente para el producto: Lomo fino de res (Disponible: 7750 g)");
        assertThat(message(expect(cashier, post("/api/v1/sales"), saleJson("9999999", item(ground, 100001)), 400)))
                .isEqualTo("El peso debe estar entre 1 g y 100 kg");
        expect(cashier, post("/api/v1/sales"), saleJson("1000", item(ground, 0)), 400);
        assertStock(owner, Map.of(ground, 22817, tenderloin, 7750, ribs, 9870, chorizo, 18));

        // Until the provider accepts kilos (phase P2), a weighed sale stays a ticket: no electronic invoice.
        assertThat(message(expect(owner, post("/api/v1/billing/sales/" + id(sale1) + "/retry"), 409)))
                .isEqualTo("Las ventas con productos por peso todavía no se facturan electrónicamente: quedan como tiquete");
        assertThat(count("electronic_invoices")).isZero();

        // --- 4. A customer brings back 480 g of the ribs: 480 of 2.480 g of 54.560 = 10.560, and the grams go back.
        long ribsLine = ((List<Number>) JsonPath.read(sale2, "$.items[?(@.productId == " + ribs + ")].id")).get(0).longValue();
        String refund = expect(cashier, post("/api/v1/sales/" + id(sale2) + "/returns"), """
                {"reason":"La costilla le sobró","items":[{"saleItemId":%d,"quantity":480}]}""".formatted(ribsLine), 201);
        assertMoney(refund, "$.totalRefund", "10560");
        // More than what is left of the line is refused.
        expect(cashier, post("/api/v1/sales/" + id(sale2) + "/returns"), """
                {"reason":"Otra vez","items":[{"saleItemId":%d,"quantity":2001}]}""".formatted(ribsLine), 400);

        // --- 5. The owner writes off 200 g of ground beef (shrinkage) and finds 50 g more tenderloin when counting.
        expect(owner, post("/api/v1/inventory/movements"), """
                {"productId":%d,"movementType":"EXIT","quantity":200,"reason":"Merma por oreo"}""".formatted(ground), 201);
        expect(owner, post("/api/v1/inventory/movements"), """
                {"productId":%d,"movementType":"AJUSTE","quantity":50,"reason":"Conteo físico"}""".formatted(tenderloin), 201);

        // --- 6. Sale 3 is voided while the till is still open: the cashier asks, the owner approves.
        long correction = id(expect(cashier, post("/api/v1/sales/" + id(sale3) + "/corrections"),
                "{\"type\":\"VOID\",\"reason\":\"El cliente no se llevó la carne\"}", 201));
        expect(owner, post("/api/v1/sales/corrections/" + correction + "/approve"), "{\"note\":\"Aprobado\"}", 200);
        assertThat((Boolean) JsonPath.read(expect(owner, get("/api/v1/sales/" + id(sale3)), 200), "$.voided")).isTrue();

        // 25.000 − 1.350 − 833 (sold, then voided: back) − 200 of shrinkage; 8.500 − 750 + 50; 12.350 − 2.480 + 480.
        assertStock(owner, Map.of(ground, 23450, tenderloin, 7800, ribs, 10350, chorizo, 18));

        // The ground beef kardex tells the whole story in grams, newest first.
        String kardex = expect(owner, get("/api/v1/inventory/movements").param("productId", String.valueOf(ground))
                .param("size", "50"), 200);
        assertThat((List<String>) JsonPath.read(kardex, "$.content[*].movementType"))
                .containsExactly("DEVOLUCION_VENTA", "DEVOLUCION_VENTA", "EXIT", "VENTA", "VENTA", "VENTA", "COMPRA");
        assertThat((List<Integer>) JsonPath.read(kardex, "$.content[*].quantity"))
                .containsExactly(333, 500, 200, 333, 500, 1350, 25000);
        assertThat((Integer) JsonPath.read(kardex, "$.content[0].newStock")).isEqualTo(23450);

        // A product that already moved can no longer switch between weight and units.
        assertThat(message(expect(owner, put("/api/v1/products/" + ground), """
                {"name":"Carne molida de res","categoryId":%d,"purchasePrice":18000,"salePrice":28500,"minStock":2000,
                 "taxRate":0,"soldByWeight":false}""".formatted(categoryId), 400)))
                .isEqualTo("No se puede cambiar la venta por peso de un producto que ya tiene stock, ventas, compras "
                        + "o movimientos de inventario: crea otro producto");

        // Tenderloin is at 7,8 kg, under its 8 kg minimum: time to order more.
        String lowStock = expect(owner, get("/api/v1/reports/stock").param("belowMinStock", "true"), 200);
        assertThat((List<Number>) JsonPath.read(lowStock, "$[*].productId")).extracting(Number::longValue)
                .containsExactly(tenderloin);

        // --- 7. Closing the till: 100.000 + 65.475 + 90.560 − 10.560 refunded (the voided sale does not count).
        String current = expect(cashier, get("/api/v1/cash-sessions/current"), 200);
        assertMoney(current, "$.expectedCash", "245475");
        String closed = expect(cashier, post("/api/v1/cash-sessions/" + till + "/close"), "{\"countedCash\":245475}", 200);
        assertThat((String) JsonPath.read(closed, "$.status")).isEqualTo("CLOSED");
        assertMoney(closed, "$.difference", "0");

        // --- 8. The owner's reports: margins per kilo on the grams sold (the voided sale left out).
        String from = LocalDateTime.now().minusDays(1).truncatedTo(ChronoUnit.SECONDS).format(ISO);
        String to = LocalDateTime.now().plusDays(1).truncatedTo(ChronoUnit.SECONDS).format(ISO);
        String profit = expect(owner, get("/api/v1/reports/profitability").param("dateFrom", from).param("dateTo", to), 200);
        assertMoney(profit, "$[?(@.productId == " + ground + ")].profitAmount", "14175");     // 10.500/kg × 1,35 kg
        assertMoney(profit, "$[?(@.productId == " + tenderloin + ")].profitAmount", "12000"); // 16.000/kg × 0,75 kg
        assertMoney(profit, "$[?(@.productId == " + ribs + ")].profitAmount", "19840");       // 8.000/kg × 2,48 kg
        assertMoney(profit, "$[?(@.productId == " + chorizo + ")].profitAmount", "9000");     // 4.500 × 2

        // Best sellers rank weighed products by their kilos: 2,48 kg ribs, 2 chorizos, 1,35 kg ground, 0,75 kg tenderloin.
        String top = expect(owner, get("/api/v1/reports/top-products").param("dateFrom", from).param("dateTo", to), 200);
        assertThat((List<Number>) JsonPath.read(top, "$[*].productId")).extracting(Number::longValue)
                .containsExactly(ribs, chorizo, ground, tenderloin);
        assertThat((List<Boolean>) JsonPath.read(top, "$[*].soldByWeight")).containsExactly(true, false, true, true);
        assertThat((List<Integer>) JsonPath.read(top, "$[*].quantitySold")).containsExactly(2480, 2, 1350, 750);
    }

    // ---------------------------------------------------------------- helpers

    private String login(String username) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType("application/json")
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, PASSWORD)))
                .andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.token");
        assertThat(token).as("login of " + username).isNotBlank();
        return "Bearer " + token;
    }

    /** Categories are a global catalog any signed-in user can read. */
    private long categoryId(String auth, String name) throws Exception {
        String categories = expect(auth, get("/api/v1/categories"), 200);
        return ((List<Number>) JsonPath.read(categories, "$[?(@.name == '" + name + "')].id")).get(0).longValue();
    }

    private long createProduct(String auth, String code, String name, long categoryId, String costPerKilo,
                               String pricePerKilo, int minGrams, String plu) throws Exception {
        return id(expect(auth, post("/api/v1/products"),
                productJson(code, name, categoryId, costPerKilo, pricePerKilo, minGrams, 0, true, plu), 201));
    }

    private long createUnitProduct(String auth, String code, String name, long categoryId, String cost, String price,
                                   int minUnits) throws Exception {
        return id(expect(auth, post("/api/v1/products"),
                productJson(code, name, categoryId, cost, price, minUnits, 0, false, null), 201));
    }

    private static String productJson(String code, String name, long categoryId, String purchasePrice, String salePrice,
                                      int minStock, int stock, boolean weighed, String plu) {
        return """
                {"internalCode":"%s","name":"%s","categoryId":%d,"purchasePrice":%s,"salePrice":%s,"minStock":%d,
                 "quantityAvailable":%d,"taxRate":0,"soldByWeight":%s,"scalePlu":%s}"""
                .formatted(code, name, categoryId, purchasePrice, salePrice, minStock, stock, weighed,
                        plu == null ? "null" : "\"" + plu + "\"");
    }

    private static String item(long productId, int quantity) {
        return "{\"productId\":%d,\"quantity\":%d}".formatted(productId, quantity);
    }

    private static String saleJson(String cashReceived, String... items) {
        return "{\"items\":[%s],\"paymentMethod\":\"CASH\",\"cashReceived\":%s,\"sendElectronicInvoice\":false}"
                .formatted(String.join(",", items), cashReceived);
    }

    private String sell(String auth, String cashReceived, String... items) throws Exception {
        return expect(auth, post("/api/v1/sales").header("Idempotency-Key", UUID.randomUUID().toString()),
                saleJson(cashReceived, items), 201);
    }

    /** Stock of each product as the owner sees it through the API. */
    private void assertStock(String auth, Map<Long, Integer> expected) throws Exception {
        for (var entry : expected.entrySet()) {
            String product = expect(auth, get("/api/v1/products/" + entry.getKey()), 200);
            assertThat((Integer) JsonPath.read(product, "$.quantityAvailable"))
                    .as("stock of " + JsonPath.read(product, "$.name")).isEqualTo(entry.getValue());
        }
    }

    private String expect(String auth, MockHttpServletRequestBuilder request, int status) throws Exception {
        return expect(auth, request, null, status);
    }

    private String expect(String auth, MockHttpServletRequestBuilder request, String body, int status) throws Exception {
        if (auth != null) {
            request.header("Authorization", auth);
        }
        if (body != null) {
            request.contentType("application/json").content(body);
        }
        var response = mvc.perform(request).andReturn().getResponse();
        String content = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as("HTTP status, body: " + content).isEqualTo(status);
        return content;
    }

    private static long id(String json) {
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private static String message(String json) {
        return JsonPath.read(json, "$.message");
    }

    /** A money amount, single value or the only match of a filter, compared by value (scale aside). */
    private static void assertMoney(String json, String path, String expected) {
        Object value = JsonPath.read(json, path);
        if (value instanceof List<?> list) {
            assertThat(list).as(path).hasSize(1);
            value = list.get(0);
        }
        assertThat(new BigDecimal(value.toString())).as(path).isEqualByComparingTo(expected);
    }

    private long count(String table) {
        return db.sql("select count(*) from " + table).query(Long.class).single();
    }
}
