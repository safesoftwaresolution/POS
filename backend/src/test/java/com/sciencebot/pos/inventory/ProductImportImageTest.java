package com.sciencebot.pos.inventory;

import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The "Foto (URL)" column: a photo from another branch is copied into the folder of the importing store. */
@SpringBootTest(properties = "cloudflare.r2.public-url=https://cdn.test")
class ProductImportImageTest {

    private static final AtomicLong STORE_IDS = new AtomicLong(7600);

    @Autowired
    private ProductImportFacade imports;
    @Autowired
    private ProductFacade products;
    @Autowired
    private CategoryFacade categories;
    @Autowired
    private JdbcTemplate jdbc;
    @MockitoBean
    private S3Client s3;

    private Long storeId;

    @BeforeEach
    void setUp() {
        storeId = STORE_IDS.incrementAndGet();
        TenantContext.setStoreId(storeId);
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from products where store_id = ?", storeId);
        TenantContext.clear();
    }

    @Test
    void aPhotoFromAnotherStore_isCopied_andImportingAgainChangesNothing() throws IOException {
        String source = "https://cdn.test/imagenes-productos/tienda-1/abc.jpg";

        imports.importProducts(xlsx(source));

        assertEquals("https://cdn.test/imagenes-productos/tienda-" + storeId + "/abc.jpg", imageOf("F-1"));
        ArgumentCaptor<CopyObjectRequest> copy = ArgumentCaptor.forClass(CopyObjectRequest.class);
        verify(s3).copyObject(copy.capture());
        assertEquals("imagenes-productos/tienda-1/abc.jpg", copy.getValue().sourceKey());
        assertEquals(1, imports.importProducts(xlsx(source)).unchanged());
    }

    @Test
    void aForeignUrl_isIgnoredWithAWarning() throws IOException {
        ProductImportPreviewDto preview = imports.preview(xlsx("https://evil.test/photo.jpg"));

        assertEquals(1, preview.rows().get(0).warnings().size());
        imports.importProducts(xlsx("https://evil.test/photo.jpg"));
        assertNull(imageOf("F-1"));
        verify(s3, never()).copyObject(any(CopyObjectRequest.class));
    }

    @Test
    void aPhotoThatNoLongerExists_importsTheProductWithoutIt() throws IOException {
        when(s3.copyObject(any(CopyObjectRequest.class))).thenThrow(NoSuchKeyException.builder().build());

        ProductImportResultDto result = imports.importProducts(xlsx("https://cdn.test/imagenes-productos/tienda-1/gone.jpg"));

        assertEquals(1, result.created());
        assertEquals(1, result.imagesMissing());
        assertNull(imageOf("F-1"));
    }

    @Test
    void theFilledTemplate_carriesThePhotoUrl() throws IOException {
        Long category = categories.listAll().get(0).id();
        String url = "https://cdn.test/imagenes-productos/tienda-" + storeId + "/mine.jpg";
        products.createProduct(new CreateProductCommand("F-2", null, "Con foto", category, null, BigDecimal.ONE,
                BigDecimal.TEN, 0, 0, null, url, BigDecimal.ZERO, null));

        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(imports.buildTemplate(true)))) {
            Sheet sheet = workbook.getSheet("Productos");
            int column = sheet.getRow(0).getLastCellNum() - 1;
            assertEquals("Foto (URL)", sheet.getRow(0).getCell(column).getStringCellValue());
            assertEquals(url, sheet.getRow(1).getCell(column).getStringCellValue());
        }
    }

    private String imageOf(String code) {
        return products.findByInternalCodes(List.of(code)).stream().findFirst().map(ProductDto::imageUrl).orElse(null);
    }

    private InputStream xlsx(String imageUrl) throws IOException {
        String category = categories.listAll().get(0).name();
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Productos");
            String[][] rows = {
                    {"Código interno", "Nombre", "Categoría", "Precio de venta", "Foto (URL)"},
                    {"F-1", "Producto", category, "100", imageUrl}};
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) {
                    row.createCell(c).setCellValue(rows[r][c]);
                }
            }
            workbook.write(out);
            return new ByteArrayInputStream(out.toByteArray());
        }
    }
}
