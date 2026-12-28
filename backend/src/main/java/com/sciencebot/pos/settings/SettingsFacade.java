package com.sciencebot.pos.settings;

import java.util.List;
import java.util.Optional;

public interface SettingsFacade {
    SettingsDto getSettings();
    /** Settings of an explicit store, without creating them; the caller must have authorized access to that store. */
    Optional<SettingsDto> findSettings(Long storeId);
    SettingsDto updateSettings(UpdateSettingsCommand command);
    /** Point-of-sale preferences of the current store; the defaults when it has none saved. */
    PosSettingsDto getPosSettings();
    PosSettingsDto updatePosSettings(PosSettingsDto command);
    /** Whether the current store has its promotions turned on; false when it has no settings saved. */
    boolean promotionsEnabled();
    /** Turns the current store's promotions on or off, creating its settings with the defaults if missing. */
    void setPromotionsEnabled(boolean enabled);
    void seedSettings(SettingsDto defaultSettings);
    /**
     * Igual que {@link #seedSettings(SettingsDto)} pero para un local explícito, sin depender del local de la petición
     * (p. ej. al registrar el local, cuando el token aún no lo trae). No sobrescribe una configuración existente;
     * dirección y teléfono vacíos quedan "Por definir".
     */
    void seedSettings(Long storeId, SettingsDto defaultSettings);

    // --- Catálogos dinámicos (consulta entre módulos) ---

    /** Valores activos de un tema, ordenados por {@code sortOrder}. Lista vacía si el tema no existe. */
    List<ParameterValueDto> getActiveValuesByTopic(String topicCode);

    /** Valor concreto (activo o no) por tema y código. */
    Optional<ParameterValueDto> getValueByTopicAndCode(String topicCode, String valueCode);
}
