package com.sciencebot.pos.purchaseimports.internal.ports;

import tools.jackson.databind.JsonNode;

import java.util.List;

/** Vision model that turns invoice photos into a JSON object. Its answer is untrusted data. */
public interface InvoiceReader {

    record Photo(byte[] content, String mimeType) {}

    int maxPhotosPerRequest();

    JsonNode read(List<Photo> photos);
}
