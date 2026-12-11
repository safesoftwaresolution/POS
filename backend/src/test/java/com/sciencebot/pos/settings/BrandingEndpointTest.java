package com.sciencebot.pos.settings;

import com.sciencebot.pos.settings.internal.controllers.SettingsController;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BrandingEndpointTest {

    @Test
    void branding_exposes_the_tax_id_printed_on_the_ticket() {
        SettingsFacade facade = mock(SettingsFacade.class);
        when(facade.getSettings()).thenReturn(
                new SettingsDto("Tienda Don Pepe", "Calle 1", "300111", "900987654-1", "a@b.co", null));

        BrandingDto branding = new SettingsController(facade).getBranding().getBody();

        assertThat(branding).isEqualTo(new BrandingDto("Tienda Don Pepe", null, "900987654-1", "Calle 1", "300111"));
    }

    @Test
    void branding_hides_the_address_and_phone_placeholders() {
        SettingsFacade facade = mock(SettingsFacade.class);
        when(facade.getSettings()).thenReturn(
                new SettingsDto("Tienda Don Pepe", "Por definir", " ", "900987654-1", null, null));

        BrandingDto branding = new SettingsController(facade).getBranding().getBody();

        assertThat(branding.address()).isNull();
        assertThat(branding.phone()).isNull();
    }
}
