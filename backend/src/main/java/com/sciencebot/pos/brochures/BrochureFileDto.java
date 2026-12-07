package com.sciencebot.pos.brochures;

/** A brochure file of the current store, as the administrator sees it in settings. */
public record BrochureFileDto(Long id, String title, String url, String contentType, long sizeBytes, int position) {}
