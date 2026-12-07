package com.sciencebot.pos.brochures;

import java.util.List;

/** What the public page of a store shows: its name and its files in order. Nothing else about the store. */
public record PublicBrochureDto(String storeName, List<File> files) {

    public record File(String title, String url, String contentType) {}
}
