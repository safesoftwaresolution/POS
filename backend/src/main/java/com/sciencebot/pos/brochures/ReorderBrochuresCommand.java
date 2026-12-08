package com.sciencebot.pos.brochures;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/** Every file id of the store, in the order they must be shown. */
public record ReorderBrochuresCommand(@NotNull List<Long> ids) {}
