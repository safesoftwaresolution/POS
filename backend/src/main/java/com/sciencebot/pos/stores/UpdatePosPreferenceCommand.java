package com.sciencebot.pos.stores;

import jakarta.validation.constraints.NotNull;

/** Whether the store shows the point of sale. */
public record UpdatePosPreferenceCommand(@NotNull Boolean usesPos) {}
