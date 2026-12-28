package com.sciencebot.pos.exceptions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.sql.SQLException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class InternalErrorHandlingTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unexpectedErrorHidesTheExceptionTextAndLogsItUnderTheReportedCode(CapturedOutput output) {
        Exception failure = new RuntimeException(
                "could not execute statement [update products set quantity_available=?]",
                new SQLException("deadlock detected on relation \"products\""));

        ResponseEntity<Map<String, String>> response = handler.handleGeneralException(failure);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).containsOnlyKeys("error", "message");
        String message = response.getBody().get("message");
        Matcher code = Pattern.compile(
                "^Ocurrió un error interno en el servidor\\. Si persiste, reporta el código ([0-9a-f]{8})\\.$")
                .matcher(message);
        assertThat(code.matches()).as(message).isTrue();

        assertThat(output)
                .contains(code.group(1))
                .contains("could not execute statement [update products set quantity_available=?]")
                .contains("deadlock detected on relation \"products\"");
    }
}
